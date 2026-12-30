import uuid
from datetime import datetime
from typing import Any

from sqlalchemy import func, select
from sqlalchemy.dialects.postgresql import insert as pg_insert
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.models.playback import ListeningHistory, PlaybackEvent


class PlaybackRepository:
    def __init__(self, session: AsyncSession) -> None:
        self.session = session

    async def get_session_for_user(
        self, playback_session_id: uuid.UUID, user_id: uuid.UUID, *, for_update: bool = False
    ) -> ListeningHistory | None:
        stmt = (
            select(ListeningHistory)
            .options(selectinload(ListeningHistory.song))
            .where(
                ListeningHistory.playback_session_id == playback_session_id,
                ListeningHistory.user_id == user_id,
            )
        )
        if for_update:
            stmt = stmt.with_for_update()
        result = await self.session.execute(stmt)
        return result.scalar_one_or_none()

    async def get_event_by_idempotency_key(
        self, user_id: uuid.UUID, idempotency_key: str
    ) -> PlaybackEvent | None:
        result = await self.session.execute(
            select(PlaybackEvent).where(
                PlaybackEvent.user_id == user_id,
                PlaybackEvent.idempotency_key == idempotency_key,
            )
        )
        return result.scalar_one_or_none()

    async def create_listening_history(
        self,
        *,
        user_id: uuid.UUID,
        song_id: uuid.UUID,
        playback_session_id: uuid.UUID,
        started_at: datetime,
        initial_position_seconds: float,
        completion_percentage: float,
        device_type: str | None,
    ) -> ListeningHistory:
        record = ListeningHistory(
            id=uuid.uuid4(),
            user_id=user_id,
            song_id=song_id,
            playback_session_id=playback_session_id,
            started_at=started_at,
            last_position_seconds=initial_position_seconds,
            total_listened_seconds=0.0,
            completion_percentage=completion_percentage,
            completed=False,
            skipped=False,
            playback_state="playing",
            last_tick_at=started_at,
            device_type=device_type,
            created_at=started_at,
            updated_at=started_at,
        )
        self.session.add(record)
        await self.session.flush()
        return await self.get_session_for_user(playback_session_id, user_id)  # type: ignore[return-value]

    async def insert_event_idempotent(
        self,
        *,
        user_id: uuid.UUID,
        song_id: uuid.UUID,
        playback_session_id: uuid.UUID,
        event_type: str,
        position_seconds: float,
        occurred_at: datetime,
        device_type: str | None,
        metadata: dict[str, Any],
        idempotency_key: str,
    ) -> tuple[PlaybackEvent | None, bool]:
        """Returns `(event_or_none, was_inserted)`. False means duplicate idempotency_key ignored."""
        stmt = (
            pg_insert(PlaybackEvent)
            .values(
                id=uuid.uuid4(),
                user_id=user_id,
                song_id=song_id,
                playback_session_id=playback_session_id,
                event_type=event_type,
                position_seconds=position_seconds,
                occurred_at=occurred_at,
                device_type=device_type,
                metadata=metadata or {},
                idempotency_key=idempotency_key,
            )
            .on_conflict_do_nothing(constraint="uq_playback_events_user_idempotency")
            .returning(PlaybackEvent)
        )
        result = await self.session.execute(stmt)
        event = result.scalar_one_or_none()
        return event, event is not None

    async def list_events_for_session(
        self, playback_session_id: uuid.UUID, user_id: uuid.UUID
    ) -> list[PlaybackEvent]:
        result = await self.session.execute(
            select(PlaybackEvent)
            .where(
                PlaybackEvent.playback_session_id == playback_session_id,
                PlaybackEvent.user_id == user_id,
            )
            .order_by(PlaybackEvent.occurred_at.asc(), PlaybackEvent.id.asc())
        )
        return list(result.scalars().all())

    async def list_continue_listening(
        self,
        user_id: uuid.UUID,
        *,
        min_position_seconds: float,
        max_completion_percent: float,
        limit: int,
    ) -> list[ListeningHistory]:
        """Most recent unfinished session per distinct song."""
        subq = (
            select(
                ListeningHistory.id.label("hid"),
                func.row_number()
                .over(
                    partition_by=ListeningHistory.song_id,
                    order_by=ListeningHistory.updated_at.desc(),
                )
                .label("rn"),
            )
            .where(
                ListeningHistory.user_id == user_id,
                ListeningHistory.completed.is_(False),
                ListeningHistory.last_position_seconds >= min_position_seconds,
                ListeningHistory.completion_percentage < max_completion_percent,
            )
            .subquery()
        )
        stmt = (
            select(ListeningHistory)
            .options(selectinload(ListeningHistory.song))
            .join(subq, ListeningHistory.id == subq.c.hid)
            .where(subq.c.rn == 1)
            .order_by(ListeningHistory.updated_at.desc())
            .limit(limit)
        )
        result = await self.session.execute(stmt)
        return list(result.scalars().all())
