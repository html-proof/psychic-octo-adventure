import uuid

from sqlalchemy import desc, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.models.history import SearchHistory
from app.models.library import (
    SavedAlbum,
    SavedArtist,
    SavedPlaylist,
    UserLibrary,
    UserPlaylist,
)
from app.models.playback import ListeningHistory
from app.models.song import Song
from app.models.user import User
from app.repositories.user_repository import UserRepository
from app.schemas.user import (
    OnboardingArtistOption,
    OnboardingCompleteRequest,
    OnboardingCompleteResponse,
    OnboardingGenreOption,
    OnboardingLanguageOption,
    UserPreferencesResponse,
    UserPreferencesUpdateRequest,
    UserProfileResponse,
    UserStatsResponse,
    UserUpdateRequest,
)

SUPPORTED_LANGUAGES: list[OnboardingLanguageOption] = [
    OnboardingLanguageOption(code="hi", name="Hindi"),
    OnboardingLanguageOption(code="pa", name="Punjabi"),
    OnboardingLanguageOption(code="ta", name="Tamil"),
    OnboardingLanguageOption(code="te", name="Telugu"),
    OnboardingLanguageOption(code="ml", name="Malayalam"),
    OnboardingLanguageOption(code="kn", name="Kannada"),
    OnboardingLanguageOption(code="bn", name="Bengali"),
    OnboardingLanguageOption(code="mr", name="Marathi"),
    OnboardingLanguageOption(code="gu", name="Gujarati"),
    OnboardingLanguageOption(code="bho", name="Bhojpuri"),
    OnboardingLanguageOption(code="ur", name="Urdu"),
    OnboardingLanguageOption(code="en", name="English"),
]

SUPPORTED_GENRES: list[OnboardingGenreOption] = [
    OnboardingGenreOption(slug="bollywood", name="Bollywood"),
    OnboardingGenreOption(slug="romantic", name="Romantic"),
    OnboardingGenreOption(slug="punjabi", name="Punjabi"),
    OnboardingGenreOption(slug="party", name="Party"),
    OnboardingGenreOption(slug="pop", name="Pop"),
    OnboardingGenreOption(slug="hip-hop", name="Hip Hop"),
    OnboardingGenreOption(slug="indie", name="Indie"),
    OnboardingGenreOption(slug="classical", name="Classical"),
    OnboardingGenreOption(slug="devotional", name="Devotional"),
    OnboardingGenreOption(slug="folk", name="Folk"),
    OnboardingGenreOption(slug="sufi", name="Sufi"),
    OnboardingGenreOption(slug="chill", name="Chill"),
    OnboardingGenreOption(slug="workout", name="Workout"),
    OnboardingGenreOption(slug="rock", name="Rock"),
]

CURATED_ONBOARDING_ARTISTS: list[OnboardingArtistOption] = [
    OnboardingArtistOption(id="2", seokey="arijit-singh", name="Arijit Singh", language="Hindi", genre="Romantic"),
    OnboardingArtistOption(id="1", seokey="ar-rahman", name="A.R. Rahman", language="Tamil", genre="Classical"),
    OnboardingArtistOption(id="42", seokey="shreya-ghoshal", name="Shreya Ghoshal", language="Hindi", genre="Bollywood"),
    OnboardingArtistOption(id="125", seokey="diljit-dosanjh", name="Diljit Dosanjh", language="Punjabi", genre="Pop"),
    OnboardingArtistOption(id="19", seokey="pritam", name="Pritam", language="Hindi", genre="Bollywood"),
    OnboardingArtistOption(id="44", seokey="anirudh-ravichander", name="Anirudh Ravichander", language="Tamil", genre="Electronic"),
    OnboardingArtistOption(id="103", seokey="sid-sriram", name="Sid Sriram", language="Telugu", genre="Romantic"),
    OnboardingArtistOption(id="91", seokey="ap-dhillon", name="AP Dhillon", language="Punjabi", genre="Hip Hop"),
    OnboardingArtistOption(id="54", seokey="sonu-nigam", name="Sonu Nigam", language="Hindi", genre="Bollywood"),
    OnboardingArtistOption(id="39741", seokey="jubin-nautiyal", name="Jubin Nautiyal", language="Hindi", genre="Romantic"),
    OnboardingArtistOption(id="56", seokey="sunidhi-chauhan", name="Sunidhi Chauhan", language="Hindi", genre="Bollywood"),
    OnboardingArtistOption(id="111", seokey="badshah", name="Badshah", language="Hindi", genre="Hip Hop"),
    OnboardingArtistOption(id="817522", seokey="jack-harlow", name="Jack Harlow", language="English", genre="Hip Hop"),
    OnboardingArtistOption(id="770", seokey="the-weeknd", name="The Weeknd", language="English", genre="R&B"),
    OnboardingArtistOption(id="849", seokey="taylor-swift", name="Taylor Swift", language="English", genre="Pop"),
    OnboardingArtistOption(id="188", seokey="coldplay", name="Coldplay", language="English", genre="Rock"),
]


class UserService:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session
        self.repo = UserRepository(session)

    async def get_profile(self, user: User) -> UserProfileResponse:
        return UserProfileResponse.model_validate(user)

    async def update_profile(self, user: User, payload: UserUpdateRequest) -> UserProfileResponse:
        updated = await self.repo.update_profile(
            user,
            display_name=payload.display_name,
            profile_image=payload.profile_image,
            preferred_language=payload.preferred_language,
            fields_set=set(payload.model_fields_set),
        )
        await self.session.commit()
        await self.session.refresh(updated)
        return UserProfileResponse.model_validate(updated)

    def get_onboarding_languages(self) -> list[OnboardingLanguageOption]:
        return SUPPORTED_LANGUAGES

    def get_onboarding_genres(self) -> list[OnboardingGenreOption]:
        return SUPPORTED_GENRES

    def get_onboarding_artists(
        self, *, language: str | None = None, genre: str | None = None
    ) -> list[OnboardingArtistOption]:
        items = CURATED_ONBOARDING_ARTISTS
        if language:
            lang_low = language.strip().lower()
            items = [a for a in items if a.language.lower() == lang_low]
        else:
            # Default to Indian artists unless English/international is explicitly requested.
            items = [a for a in items if a.language.lower() != "english"]
        if genre:
            genre_low = genre.strip().lower()
            items = [a for a in items if a.genre.lower() == genre_low]
        return items

    async def get_preferences(self, user: User) -> UserPreferencesResponse:
        prefs = await self.repo.get_preferences(user.id)
        if prefs is None:
            prefs = await self.repo.upsert_preferences(
                user.id,
                preferred_languages=[user.preferred_language] if user.preferred_language else [],
                preferred_artists=[],
                preferred_genres=[],
            )
            await self.session.commit()
        return UserPreferencesResponse.model_validate(prefs)

    async def update_preferences(
        self, user: User, payload: UserPreferencesUpdateRequest
    ) -> UserPreferencesResponse:
        dedup_langs = list(dict.fromkeys(l.strip() for l in payload.preferred_languages if l.strip()))
        dedup_genres = list(dict.fromkeys(g.strip() for g in payload.preferred_genres if g.strip()))
        artists = [a.model_dump(exclude_none=True) for a in payload.preferred_artists]
        prefs = await self.repo.upsert_preferences(
            user.id,
            preferred_languages=dedup_langs,
            preferred_artists=artists,
            preferred_genres=dedup_genres,
        )
        if dedup_langs and not user.preferred_language:
            user.preferred_language = dedup_langs[0]
        await self.session.commit()
        await self.session.refresh(prefs)
        return UserPreferencesResponse.model_validate(prefs)

    async def complete_onboarding(
        self, user: User, payload: OnboardingCompleteRequest
    ) -> OnboardingCompleteResponse:
        dedup_langs = list(dict.fromkeys(l.strip() for l in payload.preferred_languages if l.strip()))
        dedup_genres = list(dict.fromkeys(g.strip() for g in payload.preferred_genres if g.strip()))
        artists = [a.model_dump(exclude_none=True) for a in payload.preferred_artists]
        prefs = await self.repo.upsert_preferences(
            user.id,
            preferred_languages=dedup_langs,
            preferred_artists=artists,
            preferred_genres=dedup_genres,
        )
        user.onboarding_completed = True
        if dedup_langs:
            user.preferred_language = dedup_langs[0]
        await self.session.commit()
        await self.session.refresh(user)
        await self.session.refresh(prefs)
        return OnboardingCompleteResponse(
            onboarding_completed=True,
            preferred_language=user.preferred_language,
            preferences=UserPreferencesResponse.model_validate(prefs),
        )

    async def get_stats(self, user_id: uuid.UUID) -> UserStatsResponse:
        lh_stats = (
            await self.session.execute(
                select(
                    func.count(ListeningHistory.id),
                    func.count(ListeningHistory.id).filter(ListeningHistory.completed.is_(True)),
                    func.count(ListeningHistory.id).filter(ListeningHistory.skipped.is_(True)),
                    func.count(func.distinct(ListeningHistory.song_id)),
                    func.coalesce(func.sum(ListeningHistory.total_listened_seconds), 0.0),
                ).where(ListeningHistory.user_id == user_id)
            )
        ).one()

        total_searches = (
            await self.session.execute(
                select(func.count(SearchHistory.id)).where(SearchHistory.user_id == user_id)
            )
        ).scalar_one()

        favorite_songs = (
            await self.session.execute(
                select(func.count(UserLibrary.id)).where(
                    UserLibrary.user_id == user_id, UserLibrary.is_favorite.is_(True)
                )
            )
        ).scalar_one()

        saved_albums = (
            await self.session.execute(
                select(func.count(SavedAlbum.id)).where(SavedAlbum.user_id == user_id)
            )
        ).scalar_one()
        saved_artists = (
            await self.session.execute(
                select(func.count(SavedArtist.id)).where(SavedArtist.user_id == user_id)
            )
        ).scalar_one()
        saved_playlists = (
            await self.session.execute(
                select(func.count(SavedPlaylist.id)).where(SavedPlaylist.user_id == user_id)
            )
        ).scalar_one()
        custom_playlists = (
            await self.session.execute(
                select(func.count(UserPlaylist.id)).where(UserPlaylist.user_id == user_id)
            )
        ).scalar_one()

        top_lang_rows = (
            await self.session.execute(
                select(Song.language, func.count(ListeningHistory.id).label("plays"))
                .join(ListeningHistory, ListeningHistory.song_id == Song.id)
                .where(ListeningHistory.user_id == user_id, Song.language.is_not(None))
                .group_by(Song.language)
                .order_by(desc("plays"))
                .limit(5)
            )
        ).all()

        top_artist_rows = (
            await self.session.execute(
                select(Song.artist_name, func.count(ListeningHistory.id).label("plays"))
                .join(ListeningHistory, ListeningHistory.song_id == Song.id)
                .where(ListeningHistory.user_id == user_id, Song.artist_name.is_not(None))
                .group_by(Song.artist_name)
                .order_by(desc("plays"))
                .limit(5)
            )
        ).all()

        return UserStatsResponse(
            user_id=user_id,
            total_plays=int(lh_stats[0] or 0),
            completed_plays=int(lh_stats[1] or 0),
            skipped_plays=int(lh_stats[2] or 0),
            unique_songs_played=int(lh_stats[3] or 0),
            total_listening_seconds=round(float(lh_stats[4] or 0.0), 2),
            total_searches=int(total_searches or 0),
            favorite_songs_count=int(favorite_songs or 0),
            saved_albums_count=int(saved_albums or 0),
            saved_artists_count=int(saved_artists or 0),
            saved_playlists_count=int(saved_playlists or 0),
            custom_playlists_count=int(custom_playlists or 0),
            top_languages=[{"language": r[0], "plays": int(r[1])} for r in top_lang_rows],
            top_artists=[{"artist": r[0], "plays": int(r[1])} for r in top_artist_rows],
        )
