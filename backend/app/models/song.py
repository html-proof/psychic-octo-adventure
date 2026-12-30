from typing import Any

from sqlalchemy import CheckConstraint, Index, Integer, String, Text, UniqueConstraint
from sqlalchemy.dialects.postgresql import JSONB
from sqlalchemy.orm import Mapped, mapped_column

from app.core.database import Base
from app.models.mixins import UTCTimestampMixin, UUIDPrimaryKeyMixin


class Song(UUIDPrimaryKeyMixin, UTCTimestampMixin, Base):
    """Canonical song metadata table shared across all users (no duplicate metadata per user)."""

    __tablename__ = "songs"
    __table_args__ = (
        UniqueConstraint("provider", "provider_song_id", name="uq_songs_provider_song_id"),
        CheckConstraint("duration IS NULL OR duration >= 0", name="duration_non_negative"),
        Index("ix_songs_language", "language"),
        Index("ix_songs_genre", "genre"),
        Index("ix_songs_artist_name", "artist_name"),
        Index("ix_songs_title", "title"),
    )

    provider: Mapped[str] = mapped_column(String(32), nullable=False, default="gaana")
    provider_song_id: Mapped[str] = mapped_column(String(200), nullable=False)
    title: Mapped[str] = mapped_column(String(500), nullable=False)
    artist_name: Mapped[str | None] = mapped_column(String(500), nullable=True)
    album_name: Mapped[str | None] = mapped_column(String(500), nullable=True)
    album_id: Mapped[str | None] = mapped_column(String(200), nullable=True)
    language: Mapped[str | None] = mapped_column(String(64), nullable=True)
    genre: Mapped[str | None] = mapped_column(String(256), nullable=True)
    duration: Mapped[int | None] = mapped_column(Integer, nullable=True)
    artwork_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    song_metadata: Mapped[dict[str, Any]] = mapped_column(
        "metadata", JSONB, default=dict, server_default="{}", nullable=False
    )
