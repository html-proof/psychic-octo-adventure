import uuid
from datetime import datetime
from typing import TYPE_CHECKING, Any

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    DateTime,
    Float,
    ForeignKey,
    Index,
    String,
    UniqueConstraint,
    func,
)
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base
from app.models.mixins import UTCTimestampMixin, UUIDPrimaryKeyMixin, utc_now

if TYPE_CHECKING:
    from app.models.song import Song
    from app.models.user import User

PLAYBACK_EVENT_TYPES = (
    "play",
    "pause",
    "resume",
    "seek",
    "skip",
    "next",
    "previous",
    "completed",
    "stopped",
)

PLAYBACK_STATES = ("playing", "paused", "stopped", "completed")


class ListeningHistory(UUIDPrimaryKeyMixin, UTCTimestampMixin, Base):
    """One logical listening record per playback session."""

    __tablename__ = "listening_history"
    __table_args__ = (
        UniqueConstraint("playback_session_id", name="uq_listening_history_playback_session_id"),
        CheckConstraint("last_position_seconds >= 0", name="last_position_non_negative"),
        CheckConstraint("total_listened_seconds >= 0", name="total_listened_non_negative"),
        CheckConstraint(
            "completion_percentage >= 0 AND completion_percentage <= 100",
            name="completion_percentage_range",
        ),
        CheckConstraint(
            "playback_state IN ('playing', 'paused', 'stopped', 'completed')",
            name="valid_playback_state",
        ),
        Index("ix_listening_history_user_updated_at", "user_id", "updated_at"),
        Index("ix_listening_history_user_song", "user_id", "song_id"),
        Index("ix_listening_history_user_completed", "user_id", "completed"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("users.id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    song_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("songs.id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    playback_session_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        nullable=False,
        default=uuid.uuid4,
    )
    started_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )
    last_position_seconds: Mapped[float] = mapped_column(
        Float, default=0.0, server_default="0", nullable=False
    )
    total_listened_seconds: Mapped[float] = mapped_column(
        Float, default=0.0, server_default="0", nullable=False
    )
    completion_percentage: Mapped[float] = mapped_column(
        Float, default=0.0, server_default="0", nullable=False
    )
    completed: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default="false", nullable=False
    )
    skipped: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default="false", nullable=False
    )
    playback_state: Mapped[str] = mapped_column(
        String(16), default="playing", server_default="playing", nullable=False
    )
    last_tick_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )
    device_type: Mapped[str | None] = mapped_column(String(64), nullable=True)

    user: Mapped["User"] = relationship(back_populates="listening_history")
    song: Mapped["Song"] = relationship()


class PlaybackEvent(UUIDPrimaryKeyMixin, Base):
    """Immutable append-only log of playback events for auditing & state reconstruction."""

    __tablename__ = "playback_events"
    __table_args__ = (
        UniqueConstraint("user_id", "idempotency_key", name="uq_playback_events_user_idempotency"),
        CheckConstraint("position_seconds >= 0", name="position_seconds_non_negative"),
        CheckConstraint(
            "event_type IN ('play', 'pause', 'resume', 'seek', 'skip', 'next', 'previous', 'completed', 'stopped')",
            name="valid_event_type",
        ),
        Index("ix_playback_events_session_occurred", "playback_session_id", "occurred_at"),
        Index("ix_playback_events_user_occurred", "user_id", "occurred_at"),
        Index("ix_playback_events_user_song", "user_id", "song_id"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("users.id", ondelete="CASCADE"),
        nullable=False,
    )
    song_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("songs.id", ondelete="CASCADE"),
        nullable=False,
    )
    playback_session_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        nullable=False,
    )
    event_type: Mapped[str] = mapped_column(String(16), nullable=False)
    position_seconds: Mapped[float] = mapped_column(Float, nullable=False, default=0.0, server_default="0")
    occurred_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )
    device_type: Mapped[str | None] = mapped_column(String(64), nullable=True)
    event_metadata: Mapped[dict[str, Any]] = mapped_column(
        "metadata", JSONB, default=dict, server_default="{}", nullable=False
    )
    idempotency_key: Mapped[str] = mapped_column(String(128), nullable=False)

    user: Mapped["User"] = relationship(back_populates="playback_events")
    song: Mapped["Song"] = relationship()
