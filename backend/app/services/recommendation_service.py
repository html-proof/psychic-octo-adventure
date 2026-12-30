import math
import uuid
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from typing import Protocol

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.exceptions import NotFoundError
from app.models.library import SavedArtist, UserLibrary
from app.models.playback import ListeningHistory
from app.models.song import Song
from app.models.user import User
from app.repositories.history_repository import HistoryRepository
from app.repositories.music_repository import MusicRepository
from app.repositories.playback_repository import PlaybackRepository
from app.repositories.recommendation_repository import RecommendationRepository
from app.repositories.user_repository import UserRepository
from app.schemas.playback import PlaybackSongSummary
from app.schemas.recommendation import (
    RecommendationFeedResponse,
    RecommendationInteractionRequest,
    RecommendationInteractionResponse,
    RecommendationSection,
    RecommendedSongItem,
)


def _split_tokens(value: str | None) -> list[str]:
    if not value:
        return []
    return [part.strip().lower() for part in value.split(",") if part.strip()]


@dataclass
class UserTasteProfile:
    """Aggregated PostgreSQL signals for deterministic rule-based scoring."""

    preferred_languages: set[str] = field(default_factory=set)
    preferred_genres: set[str] = field(default_factory=set)
    preferred_artists: set[str] = field(default_factory=set)
    favorite_song_ids: set[uuid.UUID] = field(default_factory=set)
    search_tokens: set[str] = field(default_factory=set)
    play_counts: Counter[uuid.UUID] = field(default_factory=Counter)
    completed_counts: Counter[uuid.UUID] = field(default_factory=Counter)
    skip_counts: Counter[uuid.UUID] = field(default_factory=Counter)
    listened_artist_weights: Counter[str] = field(default_factory=Counter)
    listened_genre_weights: Counter[str] = field(default_factory=Counter)
    listened_language_weights: Counter[str] = field(default_factory=Counter)
    interaction_boosts: defaultdict[uuid.UUID, float] = field(default_factory=lambda: defaultdict(float))
    recently_played_ids: list[uuid.UUID] = field(default_factory=list)
    dismissed_song_ids: set[uuid.UUID] = field(default_factory=set)

    @property
    def is_cold_start(self) -> bool:
        return not (
            self.play_counts
            or self.favorite_song_ids
            or self.preferred_languages
            or self.preferred_genres
            or self.preferred_artists
            or self.search_tokens
        )


class RecommendationStrategy(Protocol):
    """Pluggable interface so an ML ranker can replace rule-based scoring later."""

    version: str

    def score_song(self, song: Song, profile: UserTasteProfile) -> tuple[float, list[str]]:
        ...


class RuleBasedRecommendationStrategy:
    """
    Transparent, deterministic multi-signal rule-based ranker.
    NOT an AI/ML model; designed so an ML model can implement `RecommendationStrategy` later.
    """

    version = "rule_based_v1"

    def score_song(self, song: Song, profile: UserTasteProfile) -> tuple[float, list[str]]:
        score = 1.0  # baseline discovery score
        reasons: list[str] = []

        if song.id in profile.dismissed_song_ids:
            return -100.0, ["dismissed_by_user"]

        song_lang = (song.language or "").strip().lower()
        song_artists = _split_tokens(song.artist_name)
        song_genres = _split_tokens(song.genre)
        title_low = (song.title or "").lower()

        # 1. Onboarding language preferences
        if song_lang and song_lang in profile.preferred_languages:
            score += 4.0
            reasons.append(f"matches_preferred_language:{song.language}")
        elif song_lang and profile.listened_language_weights[song_lang] > 0:
            score += min(3.0, math.log1p(profile.listened_language_weights[song_lang]) * 1.5)
            reasons.append(f"matches_listening_language:{song.language}")

        # 2. Preferred / favorite artists
        matched_pref_artist = next((a for a in song_artists if a in profile.preferred_artists), None)
        if matched_pref_artist:
            score += 5.0
            reasons.append(f"preferred_artist:{matched_pref_artist}")

        # 3. Learned artist affinity from history
        artist_affinity = sum(profile.listened_artist_weights[a] for a in song_artists)
        if artist_affinity > 0:
            score += min(6.0, math.log1p(artist_affinity) * 2.2)
            reasons.append("similar_to_listened_artists")

        # 4. Preferred & learned genres
        if any(g in profile.preferred_genres for g in song_genres):
            score += 3.5
            reasons.append("matches_preferred_genre")
        genre_affinity = sum(profile.listened_genre_weights[g] for g in song_genres)
        if genre_affinity > 0:
            score += min(3.5, math.log1p(genre_affinity) * 1.4)
            reasons.append("matches_listening_genres")

        # 5. Search history relevance
        for token in profile.search_tokens:
            if token and (token in title_low or any(token in a for a in song_artists)):
                score += 2.5
                reasons.append("matches_search_history")
                break

        # 6. Favorite song boost
        if song.id in profile.favorite_song_ids:
            score += 4.5
            reasons.append("favorited_song")

        # 7. Repeated & completed listening boosts
        plays = profile.play_counts[song.id]
        completes = profile.completed_counts[song.id]
        if plays > 1:
            score += min(4.0, math.log1p(plays) * 1.8)
            reasons.append("repeated_listening")
        if completes > 0:
            score += min(4.5, completes * 1.5)
            reasons.append("completed_before")

        # 8. Skip penalty (reduces ranking for frequently skipped tracks)
        skips = profile.skip_counts[song.id]
        if skips > 0:
            score -= min(12.0, skips * 4.0)
            reasons.append("penalized_frequent_skip")

        # 9. Stored recommendation interaction feedback
        inter_boost = profile.interaction_boosts.get(song.id, 0.0)
        if inter_boost != 0.0:
            score += inter_boost
            reasons.append("interaction_feedback")

        # 10. Slight freshness/popularity tie-breaker from metadata
        if song.song_metadata and song.song_metadata.get("popularity"):
            try:
                pop = float(song.song_metadata["popularity"])
                score += min(1.0, max(0.0, pop / 100.0))
            except (ValueError, TypeError):
                pass

        return round(score, 3), reasons


def _apply_diversity_cap(
    scored: list[tuple[Song, float, list[str]]], *, limit: int, max_per_artist: int = 2
) -> list[RecommendedSongItem]:
    ordered = sorted(scored, key=lambda x: x[1], reverse=True)
    artist_counts: Counter[str] = Counter()
    results: list[RecommendedSongItem] = []
    deferred: list[tuple[Song, float, list[str]]] = []

    for song, score, reasons in ordered:
        if score <= -50.0:
            continue
        primary_artist = (_split_tokens(song.artist_name) or ["unknown"])[0]
        if artist_counts[primary_artist] < max_per_artist:
            results.append(
                RecommendedSongItem(
                    song=PlaybackSongSummary.model_validate(song),
                    score=score,
                    reasons=reasons,
                )
            )
            artist_counts[primary_artist] += 1
            if len(results) >= limit:
                return results
        else:
            deferred.append((song, score, reasons))

    for song, score, reasons in deferred:
        results.append(
            RecommendedSongItem(
                song=PlaybackSongSummary.model_validate(song),
                score=score,
                reasons=reasons,
            )
        )
        if len(results) >= limit:
            break
    return results


class RecommendationService:
    def __init__(
        self,
        session: AsyncSession,
        strategy: RecommendationStrategy | None = None,
    ) -> None:
        self.session = session
        self.strategy = strategy or RuleBasedRecommendationStrategy()
        self.user_repo = UserRepository(session)
        self.music_repo = MusicRepository(session)
        self.history_repo = HistoryRepository(session)
        self.playback_repo = PlaybackRepository(session)
        self.rec_repo = RecommendationRepository(session)

    async def _build_profile(self, user: User) -> tuple[UserTasteProfile, list[ListeningHistory]]:
        profile = UserTasteProfile()

        # Preferences
        prefs = await self.user_repo.get_preferences(user.id)
        if user.preferred_language:
            profile.preferred_languages.add(user.preferred_language.strip().lower())
        if prefs:
            profile.preferred_languages.update(l.strip().lower() for l in (prefs.preferred_languages or []) if l)
            profile.preferred_genres.update(g.strip().lower() for g in (prefs.preferred_genres or []) if g)
            for artist in prefs.preferred_artists or []:
                name = artist.get("name") if isinstance(artist, dict) else str(artist)
                if name:
                    profile.preferred_artists.add(name.strip().lower())

        # Saved/followed artists
        saved_artists = (
            await self.session.execute(select(SavedArtist).where(SavedArtist.user_id == user.id))
        ).scalars().all()
        for sa in saved_artists:
            profile.preferred_artists.add(sa.name.strip().lower())

        # Favorites
        favs = (
            await self.session.execute(
                select(UserLibrary).where(UserLibrary.user_id == user.id, UserLibrary.is_favorite.is_(True))
            )
        ).scalars().all()
        profile.favorite_song_ids.update(f.song_id for f in favs)

        # Search history tokens
        queries = await self.history_repo.get_recent_search_queries(user.id, limit=30)
        for q in queries:
            cleaned = q.strip().lower()
            if len(cleaned) >= 2:
                profile.search_tokens.add(cleaned)

        # Listening history
        histories = list(
            (
                await self.session.execute(
                    select(ListeningHistory)
                    .options(selectinload(ListeningHistory.song))
                    .where(ListeningHistory.user_id == user.id)
                    .order_by(ListeningHistory.updated_at.desc())
                    .limit(500)
                )
            )
            .scalars()
            .all()
        )
        seen_recent: set[uuid.UUID] = set()
        for lh in histories:
            song = lh.song
            if song is None:
                continue
            if song.id not in seen_recent:
                profile.recently_played_ids.append(song.id)
                seen_recent.add(song.id)
            profile.play_counts[song.id] += 1
            if lh.completed:
                profile.completed_counts[song.id] += 1
            if lh.skipped:
                profile.skip_counts[song.id] += 1

            weight = 0.0
            if lh.completed:
                weight += 2.5
            elif lh.skipped:
                weight -= 1.0
            else:
                weight += 1.0
            if song.id in profile.favorite_song_ids:
                weight += 1.5

            if weight > 0:
                for artist in _split_tokens(song.artist_name):
                    profile.listened_artist_weights[artist] += weight
                for genre in _split_tokens(song.genre):
                    profile.listened_genre_weights[genre] += weight
                if song.language:
                    profile.listened_language_weights[song.language.strip().lower()] += weight

        # Stored recommendation interactions
        interactions = await self.rec_repo.list_interactions_for_user(user.id, limit=300)
        weights = {"like": 4.0, "play": 2.0, "click": 1.0, "impression": 0.0, "skip": -3.0, "dismiss": -100.0}
        for inter in interactions:
            if inter.interaction_type == "dismiss":
                profile.dismissed_song_ids.add(inter.song_id)
            else:
                profile.interaction_boosts[inter.song_id] += weights.get(inter.interaction_type, 0.0)

        return profile, histories

    async def get_recommendations(self, user: User, *, limit_per_section: int = 10) -> RecommendationFeedResponse:
        profile, histories = await self._build_profile(user)
        catalog = await self.music_repo.list_catalog_songs(limit=300)
        catalog_by_id = {s.id: s for s in catalog}

        all_scored = [(s, *self.strategy.score_song(s, profile)) for s in catalog]

        # 1. Recommended for You (overall personalized ranking)
        recommended_for_you = _apply_diversity_cap(all_scored, limit=limit_per_section, max_per_artist=2)

        # 2. Based on Your Listening History (completed / repeated / learned affinities)
        history_scored = [
            (s, sc, r)
            for s, sc, r in all_scored
            if s.id in profile.play_counts or any(
                tag.startswith("similar_to_listened_artists") or tag.startswith("matches_listening_")
                for tag in r
            )
        ]
        based_on_history = _apply_diversity_cap(
            history_scored if history_scored else all_scored,
            limit=limit_per_section,
            max_per_artist=2,
        )

        # 3. Because You Like This Artist
        top_artist = None
        if profile.listened_artist_weights:
            top_artist = profile.listened_artist_weights.most_common(1)[0][0]
        elif profile.preferred_artists:
            top_artist = sorted(profile.preferred_artists)[0]

        artist_title = f"Because You Like {top_artist.title()}" if top_artist else "Because You Like This Artist"
        if top_artist:
            artist_scored = [
                (s, sc, r)
                for s, sc, r in all_scored
                if top_artist in _split_tokens(s.artist_name)
            ]
        else:
            artist_scored = []
        because_you_like_artist = _apply_diversity_cap(artist_scored, limit=limit_per_section, max_per_artist=limit_per_section)

        # 4. Recently Played
        recently_played: list[RecommendedSongItem] = []
        for sid in profile.recently_played_ids[:limit_per_section]:
            s = catalog_by_id.get(sid)
            if s:
                recently_played.append(
                    RecommendedSongItem(
                        song=PlaybackSongSummary.model_validate(s),
                        score=round(float(profile.play_counts[sid]), 2),
                        reasons=["recently_played"],
                    )
                )

        # 5. Trending in Your Language (fallback to full catalog)
        target_langs = profile.preferred_languages or set(profile.listened_language_weights.keys())
        if target_langs:
            lang_scored = [
                (s, sc, r)
                for s, sc, r in all_scored
                if (s.language or "").strip().lower() in target_langs
            ]
            lang_label = next(iter(sorted(target_langs))).title()
            trending_title = f"Trending in {lang_label}"
        else:
            lang_scored = all_scored
            trending_title = "Trending in Your Language"
        trending_in_language = _apply_diversity_cap(lang_scored or all_scored, limit=limit_per_section, max_per_artist=2)

        # 6. Discover New Music (songs user has NOT played yet)
        unplayed_scored = [(s, sc, r) for s, sc, r in all_scored if s.id not in profile.play_counts]
        discover_new_music = _apply_diversity_cap(unplayed_scored, limit=limit_per_section, max_per_artist=2)

        # 7. Similar Songs (genre/language overlap with top played or favorited song)
        anchor_genres = set(profile.preferred_genres)
        anchor_langs = set(profile.preferred_languages)
        for sid, _ in profile.completed_counts.most_common(3):
            s = catalog_by_id.get(sid)
            if s:
                anchor_genres.update(_split_tokens(s.genre))
                if s.language:
                    anchor_langs.add(s.language.strip().lower())
        if anchor_genres or anchor_langs:
            sim_scored = [
                (s, sc, r)
                for s, sc, r in all_scored
                if s.id not in profile.favorite_song_ids
                and (
                    any(g in anchor_genres for g in _split_tokens(s.genre))
                    or (s.language or "").strip().lower() in anchor_langs
                )
            ]
        else:
            sim_scored = unplayed_scored or all_scored
        similar_songs = _apply_diversity_cap(sim_scored, limit=limit_per_section, max_per_artist=2)

        # 8. Continue Listening
        continue_rows = await self.playback_repo.list_continue_listening(
            user.id, min_position_seconds=5.0, max_completion_percent=95.0, limit=limit_per_section
        )
        continue_listening = [
            RecommendedSongItem(
                song=PlaybackSongSummary.model_validate(r.song),
                score=round(r.completion_percentage, 2),
                reasons=[f"resume_at_{int(r.last_position_seconds)}s"],
            )
            for r in continue_rows
            if r.song is not None
        ]

        sections = [
            RecommendationSection(
                category="recommended_for_you",
                title="Recommended for You",
                algorithm=self.strategy.version,
                items=recommended_for_you,
            ),
            RecommendationSection(
                category="based_on_listening_history",
                title="Based on Your Listening History",
                algorithm=self.strategy.version,
                items=based_on_history,
            ),
            RecommendationSection(
                category="because_you_like_artist",
                title=artist_title,
                algorithm=self.strategy.version,
                items=because_you_like_artist,
            ),
            RecommendationSection(
                category="recently_played",
                title="Recently Played",
                algorithm=self.strategy.version,
                items=recently_played,
            ),
            RecommendationSection(
                category="trending_in_your_language",
                title=trending_title,
                algorithm=self.strategy.version,
                items=trending_in_language,
            ),
            RecommendationSection(
                category="discover_new_music",
                title="Discover New Music",
                algorithm=self.strategy.version,
                items=discover_new_music,
            ),
            RecommendationSection(
                category="similar_songs",
                title="Similar Songs",
                algorithm=self.strategy.version,
                items=similar_songs,
            ),
            RecommendationSection(
                category="continue_listening",
                title="Continue Listening",
                algorithm=self.strategy.version,
                items=continue_listening,
            ),
        ]

        return RecommendationFeedResponse(
            user_id=user.id,
            algorithm=self.strategy.version,
            is_cold_start=profile.is_cold_start,
            sections=sections,
        )

    async def record_interaction(
        self, user_id: uuid.UUID, payload: RecommendationInteractionRequest
    ) -> RecommendationInteractionResponse:
        song = await self.music_repo.get_song_by_id(payload.song_id)
        if song is None:
            raise NotFoundError("Song not found.")
        record = await self.rec_repo.log_interaction(
            user_id=user_id,
            song_id=payload.song_id,
            category=payload.category,
            interaction_type=payload.interaction_type,
            algorithm_version=self.strategy.version,
            metadata=payload.metadata,
        )
        await self.session.commit()
        await self.session.refresh(record)
        return RecommendationInteractionResponse.model_validate(record)
