import uuid
from datetime import datetime
from typing import TYPE_CHECKING, Any

from sqlalchemy import CheckConstraint, DateTime, ForeignKey, Index, String, func
from sqlalchemy.dialects.postgresql import JSONB, UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base
from app.models.mixins import UUIDPrimaryKeyMixin, utc_now

if TYPE_CHECKING:
    from app.models.song import Song
    from app.models.user import User


class RecommendationInteraction(UUIDPrimaryKeyMixin, Base):
    """Logs user feedback on recommended songs to support future ML ranking."""

    __tablename__ = "recommendation_interactions"
    __table_args__ = (
        CheckConstraint(
            "interaction_type IN ('impression', 'click', 'play', 'skip', 'like', 'dismiss')",
            name="valid_interaction_type",
        ),
        Index("ix_rec_interactions_user_created", "user_id", "created_at"),
        Index("ix_rec_interactions_user_song", "user_id", "song_id"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    song_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("songs.id", ondelete="CASCADE"), nullable=False
    )
    category: Mapped[str] = mapped_column(String(64), nullable=False)
    interaction_type: Mapped[str] = mapped_column(String(24), nullable=False)
    algorithm_version: Mapped[str] = mapped_column(
        String(32), nullable=False, default="rule_v1", server_default="rule_v1"
    )
    interaction_metadata: Mapped[dict[str, Any]] = mapped_column(
        "metadata", JSONB, default=dict, server_default="{}", nullable=False
    )
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    user: Mapped["User"] = relationship(back_populates="recommendation_interactions")
    song: Mapped["Song"] = relationship()
