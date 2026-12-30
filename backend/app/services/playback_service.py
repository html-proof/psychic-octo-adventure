import uuid
from datetime import datetime, timezone

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings, get_settings
from app.core.exceptions import AppError, NotFoundError
from app.models.playback import ListeningHistory, PlaybackEvent
from app.models.song import Song
from app.repositories.music_repository import MusicRepository
from app.repositories.playback_repository import PlaybackRepository
from app.schemas.playback import (
    ContinueListeningItem,
    PlaybackCompleteRequest,
    PlaybackEventRequest,
    PlaybackEventResponse,
    PlaybackProgressRequest,
    PlaybackReconstructionResponse,
    PlaybackSessionResponse,
    PlaybackSongSummary,
    PlaybackStartRequest,
)


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def _compute_completion(position_seconds: float, duration_seconds: int | None) -> float:
    if not duration_seconds or duration_seconds <= 0:
        return 0.0
    pct = (position_seconds / float(duration_seconds)) * 100.0
    return round(max(0.0, min(100.0, pct)), 2)


def _clamp_position(position_seconds: float, duration_seconds: int | None) -> float:
    pos = max(0.0, float(position_seconds))
    if duration_seconds and duration_seconds > 0:
        pos = min(pos, float(duration_seconds))
    return round(pos, 2)


def _to_session_response(
    record: ListeningHistory, *, duplicate_event_ignored: bool = False
) -> PlaybackSessionResponse:
    song_summary = PlaybackSongSummary.model_validate(record.song) if record.song else None
    return PlaybackSessionResponse(
        history_id=record.id,
        playback_session_id=record.playback_session_id,
        user_id=record.user_id,
        song_id=record.song_id,
        started_at=record.started_at,
        last_position_seconds=round(record.last_position_seconds, 2),
        total_listened_seconds=round(record.total_listened_seconds, 2),
        completion_percentage=round(record.completion_percentage, 2),
        completed=record.completed,
        skipped=record.skipped,
        playback_state=record.playback_state,
        device_type=record.device_type,
        updated_at=record.updated_at,
        duplicate_event_ignored=duplicate_event_ignored,
        song=song_summary,
    )


def _to_event_response(ev: PlaybackEvent) -> PlaybackEventResponse:
    return PlaybackEventResponse(
        id=ev.id,
        playback_session_id=ev.playback_session_id,
        song_id=ev.song_id,
        event_type=ev.event_type,
        position_seconds=round(ev.position_seconds, 2),
        occurred_at=ev.occurred_at,
        device_type=ev.device_type,
        metadata=ev.event_metadata or {},
        idempotency_key=ev.idempotency_key,
    )


class PlaybackService:
    """
    Server-authoritative playback session tracking.

    Key guarantees:
    - Generates a unique UUID `playback_session_id` per play start
    - One logical `listening_history` row per playback session (updated across pause/resume/seek/progress)
    - Append-only `playback_events` protected by `(user_id, idempotency_key)` uniqueness
    - Paused/stopped time is NEVER counted as listening duration
    - Client-reported listening deltas are NEVER blindly trusted; elapsed listening is derived
      from server timestamps and capped by duration & configured safeguards
    - Full session timeline can be reconstructed from stored `playback_events`
    """

    def __init__(self, session: AsyncSession, settings: Settings | None = None) -> None:
        self.session = session
        self.settings = settings or get_settings()
        self.playback_repo = PlaybackRepository(session)
        self.music_repo = MusicRepository(session)

    def _credit_elapsed(self, record: ListeningHistory, now: datetime) -> float:
        """
        Calculate credited listening seconds since last_tick_at strictly when currently playing.
        Paused, stopped, and completed states credit 0.0 seconds.
        """
        if record.playback_state != "playing":
            return 0.0
        elapsed = (now - record.last_tick_at).total_seconds()
        if elapsed <= 0:
            return 0.0
        # Anti-abuse cap for a single gap/tick interval
        credited = min(elapsed, self.settings.playback_max_tick_seconds)
        # Cap total credited listening time per logical session (allows up to 3x duration for replays)
        duration = record.song.duration if record.song and record.song.duration else None
        max_session_total = float(max(duration or 1800, 1800)) * 3.0
        remaining_budget = max(0.0, max_session_total - record.total_listened_seconds)
        return round(min(credited, remaining_budget), 2)

    async def _resolve_song(self, payload: PlaybackStartRequest) -> Song:
        if payload.song_id is not None:
            song = await self.music_repo.get_song_by_id(payload.song_id)
            if song is None:
                raise NotFoundError("Song not found.")
            return song
        if not payload.provider_song_id:
            raise AppError(
                "Either song_id or provider_song_id must be provided.",
                error_code="missing_song_identifier",
            )
        return await self.music_repo.upsert_song(
            provider=payload.provider,
            provider_song_id=payload.provider_song_id,
            title=payload.title or payload.provider_song_id,
            artist_name=payload.artist_name,
            album_name=payload.album_name,
            album_id=payload.album_id,
            language=payload.language,
            genre=payload.genre,
            duration=payload.duration_seconds,
            artwork_url=payload.artwork_url,
            metadata=payload.metadata,
        )

    async def start_playback(self, user_id: uuid.UUID, payload: PlaybackStartRequest) -> PlaybackSessionResponse:
        # Check idempotency before creating a brand-new playback session
        existing_event = await self.playback_repo.get_event_by_idempotency_key(user_id, payload.idempotency_key)
        if existing_event is not None:
            existing_record = await self.playback_repo.get_session_for_user(
                existing_event.playback_session_id, user_id
            )
            if existing_record is not None:
                return _to_session_response(existing_record, duplicate_event_ignored=True)

        song = await self._resolve_song(payload)
        now = _utc_now()
        session_id = uuid.uuid4()
        initial_pos = _clamp_position(payload.initial_position_seconds, song.duration)
        completion = _compute_completion(initial_pos, song.duration)

        record = await self.playback_repo.create_listening_history(
            user_id=user_id,
            song_id=song.id,
            playback_session_id=session_id,
            started_at=now,
            initial_position_seconds=initial_pos,
            completion_percentage=completion,
            device_type=payload.device_type,
        )
        await self.playback_repo.insert_event_idempotent(
            user_id=user_id,
            song_id=song.id,
            playback_session_id=session_id,
            event_type="play",
            position_seconds=initial_pos,
            occurred_at=now,
            device_type=payload.device_type,
            metadata=payload.metadata,
            idempotency_key=payload.idempotency_key,
        )
        await self.session.commit()
        refreshed = await self.playback_repo.get_session_for_user(session_id, user_id)
        assert refreshed is not None
        return _to_session_response(refreshed)

    async def record_event(self, user_id: uuid.UUID, payload: PlaybackEventRequest) -> PlaybackSessionResponse:
        record = await self.playback_repo.get_session_for_user(
            payload.playback_session_id, user_id, for_update=True
        )
        if record is None:
            raise NotFoundError("Playback session not found.")

        now = _utc_now()
        event_time = now
        if payload.occurred_at is not None:
            candidate = payload.occurred_at.astimezone(timezone.utc) if payload.occurred_at.tzinfo else payload.occurred_at.replace(tzinfo=timezone.utc)
            # Only accept occurred_at within a bounded window around server time to prevent timestamp spoofing
            max_skew = self.settings.playback_max_clock_skew_seconds
            if candidate <= now and (now - candidate).total_seconds() <= self.settings.playback_max_tick_seconds:
                event_time = max(candidate, record.last_tick_at)
            elif (candidate - now).total_seconds() <= max_skew:
                event_time = now

        clamped_pos = _clamp_position(payload.position_seconds, record.song.duration if record.song else None)

        _, inserted = await self.playback_repo.insert_event_idempotent(
            user_id=user_id,
            song_id=record.song_id,
            playback_session_id=record.playback_session_id,
            event_type=payload.event_type,
            position_seconds=clamped_pos,
            occurred_at=event_time,
            device_type=payload.device_type or record.device_type,
            metadata={
                **(payload.metadata or {}),
                "previous_position_seconds": round(record.last_position_seconds, 2),
                "previous_state": record.playback_state,
            },
            idempotency_key=payload.idempotency_key,
        )
        if not inserted:
            return _to_session_response(record, duplicate_event_ignored=True)

        # Credit only server-measured active playing time before state transition
        credited = self._credit_elapsed(record, event_time)
        record.total_listened_seconds = round(record.total_listened_seconds + credited, 2)
        record.last_position_seconds = clamped_pos
        record.last_tick_at = event_time
        record.updated_at = now
        if payload.device_type:
            record.device_type = payload.device_type

        duration = record.song.duration if record.song else None
        pct = _compute_completion(clamped_pos, duration)
        record.completion_percentage = max(record.completion_percentage, pct) if payload.event_type != "seek" else pct

        if payload.event_type == "play" or payload.event_type == "resume":
            record.playback_state = "playing"
        elif payload.event_type == "pause":
            record.playback_state = "paused"
        elif payload.event_type == "seek":
            # Seeking keeps current playing/paused state (do not count jump distance as listened time!)
            pass
        elif payload.event_type in ("skip", "next", "previous"):
            record.skipped = True
            record.playback_state = "stopped"
        elif payload.event_type == "stopped":
            record.playback_state = "stopped"
        elif payload.event_type == "completed":
            record.completed = True
            record.completion_percentage = 100.0
            record.playback_state = "completed"

        await self.session.commit()
        refreshed = await self.playback_repo.get_session_for_user(record.playback_session_id, user_id)
        assert refreshed is not None
        return _to_session_response(refreshed)

    async def update_progress(
        self, user_id: uuid.UUID, payload: PlaybackProgressRequest
    ) -> PlaybackSessionResponse:
        record = await self.playback_repo.get_session_for_user(
            payload.playback_session_id, user_id, for_update=True
        )
        if record is None:
            raise NotFoundError("Playback session not found.")

        now = _utc_now()
        if payload.idempotency_key:
            existing = await self.playback_repo.get_event_by_idempotency_key(user_id, payload.idempotency_key)
            if existing is not None:
                return _to_session_response(record, duplicate_event_ignored=True)

        duration = record.song.duration if record.song else None
        clamped_pos = _clamp_position(payload.position_seconds, duration)

        # Strictly server-derived elapsed time; never trust client's reported_listened_delta_seconds.
        server_credited = self._credit_elapsed(record, now)
        if payload.reported_listened_delta_seconds is not None:
            # Take the MINIMUM of server-measured elapsed (+small skew leeway) and client delta.
            effective_delta = min(
                payload.reported_listened_delta_seconds,
                server_credited + self.settings.playback_max_clock_skew_seconds,
            )
            effective_delta = min(effective_delta, self.settings.playback_max_tick_seconds)
            if record.playback_state != "playing":
                effective_delta = 0.0
        else:
            effective_delta = server_credited

        record.total_listened_seconds = round(record.total_listened_seconds + max(0.0, effective_delta), 2)
        record.last_position_seconds = clamped_pos
        record.last_tick_at = now
        record.updated_at = now
        if payload.device_type:
            record.device_type = payload.device_type

        pct = _compute_completion(clamped_pos, duration)
        record.completion_percentage = max(record.completion_percentage, pct)
        if (
            duration
            and duration > 0
            and record.completion_percentage >= self.settings.playback_completion_threshold_percent
        ):
            # Only auto-mark completed if user actually listened to meaningful portion (not instant seek)
            if record.total_listened_seconds >= min(duration * 0.5, 30.0):
                record.completed = True

        await self.session.commit()
        refreshed = await self.playback_repo.get_session_for_user(record.playback_session_id, user_id)
        assert refreshed is not None
        return _to_session_response(refreshed)

    async def complete_playback(
        self, user_id: uuid.UUID, payload: PlaybackCompleteRequest
    ) -> PlaybackSessionResponse:
        event_req = PlaybackEventRequest(
            playback_session_id=payload.playback_session_id,
            event_type="completed",
            position_seconds=payload.position_seconds,
            device_type=payload.device_type,
            idempotency_key=payload.idempotency_key,
            metadata=payload.metadata,
        )
        return await self.record_event(user_id, event_req)

    async def get_continue_listening(
        self, user_id: uuid.UUID, *, limit: int = 20
    ) -> list[ContinueListeningItem]:
        rows = await self.playback_repo.list_continue_listening(
            user_id,
            min_position_seconds=self.settings.playback_continue_listening_min_seconds,
            max_completion_percent=self.settings.playback_continue_listening_max_percent,
            limit=limit,
        )
        return [
            ContinueListeningItem(
                history_id=r.id,
                playback_session_id=r.playback_session_id,
                song=PlaybackSongSummary.model_validate(r.song),
                last_position_seconds=round(r.last_position_seconds, 2),
                total_listened_seconds=round(r.total_listened_seconds, 2),
                completion_percentage=round(r.completion_percentage, 2),
                playback_state=r.playback_state,
                updated_at=r.updated_at,
            )
            for r in rows
            if r.song is not None
        ]

    async def reconstruct_session(
        self, user_id: uuid.UUID, playback_session_id: uuid.UUID
    ) -> PlaybackReconstructionResponse:
        record = await self.playback_repo.get_session_for_user(playback_session_id, user_id)
        if record is None:
            raise NotFoundError("Playback session not found.")
        events = await self.playback_repo.list_events_for_session(playback_session_id, user_id)

        state = "stopped"
        listened_seconds = 0.0
        paused_seconds = 0.0
        last_time: datetime | None = None
        last_pos = 0.0
        completed = False
        skipped = False

        for ev in events:
            if last_time is not None:
                delta = max(0.0, (ev.occurred_at - last_time).total_seconds())
                if state == "playing":
                    listened_seconds += min(delta, self.settings.playback_max_tick_seconds)
                elif state == "paused":
                    paused_seconds += delta

            last_time = ev.occurred_at
            last_pos = ev.position_seconds

            if ev.event_type in ("play", "resume"):
                state = "playing"
            elif ev.event_type == "pause":
                state = "paused"
            elif ev.event_type in ("skip", "next", "previous"):
                skipped = True
                state = "stopped"
            elif ev.event_type == "stopped":
                state = "stopped"
            elif ev.event_type == "completed":
                completed = True
                state = "completed"

        return PlaybackReconstructionResponse(
            playback_session_id=playback_session_id,
            user_id=user_id,
            song_id=record.song_id,
            event_count=len(events),
            reconstructed_state=state,
            reconstructed_position_seconds=round(last_pos, 2),
            reconstructed_listened_seconds=round(listened_seconds, 2),
            reconstructed_paused_seconds=round(paused_seconds, 2),
            completed=completed,
            skipped=skipped,
            events=[_to_event_response(ev) for ev in events],
        )
