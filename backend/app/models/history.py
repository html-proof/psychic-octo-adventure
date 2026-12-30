import uuid
from datetime import datetime
from typing import TYPE_CHECKING

from sqlalchemy import CheckConstraint, DateTime, ForeignKey, Index, Integer, String, func
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base
from app.models.mixins import UUIDPrimaryKeyMixin, utc_now

if TYPE_CHECKING:
    from app.models.user import User


class SearchHistory(UUIDPrimaryKeyMixin, Base):
    __tablename__ = "search_history"
    __table_args__ = (
        CheckConstraint("results_count >= 0", name="results_count_non_negative"),
        Index("ix_search_history_user_searched_at", "user_id", "searched_at"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True),
        ForeignKey("users.id", ondelete="CASCADE"),
        nullable=False,
        index=True,
    )
    search_query: Mapped[str] = mapped_column(String(250), nullable=False)
    search_type: Mapped[str] = mapped_column(String(32), nullable=False, default="all", server_default="all")
    results_count: Mapped[int] = mapped_column(Integer, nullable=False, default=0, server_default="0")
    searched_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    user: Mapped["User"] = relationship(back_populates="search_history")
