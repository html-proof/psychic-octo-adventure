from datetime import datetime
from typing import TYPE_CHECKING

from sqlalchemy import Boolean, DateTime, Index, String, Text
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base
from app.models.mixins import UTCTimestampMixin, UUIDPrimaryKeyMixin

if TYPE_CHECKING:
    from app.models.history import SearchHistory
    from app.models.library import (
        SavedAlbum,
        SavedArtist,
        SavedPlaylist,
        UserLibrary,
        UserPlaylist,
    )
    from app.models.playback import ListeningHistory, PlaybackEvent
    from app.models.preferences import UserPreferences
    from app.models.recommendation import RecommendationInteraction


class User(UUIDPrimaryKeyMixin, UTCTimestampMixin, Base):
    """Application user identified internally by UUID and linked externally to Firebase UID."""

    __tablename__ = "users"
    __table_args__ = (
        Index("ix_users_email_lower", "email"),
        Index("ix_users_is_active", "is_active"),
    )

    firebase_uid: Mapped[str] = mapped_column(String(128), unique=True, nullable=False, index=True)
    email: Mapped[str | None] = mapped_column(String(320), nullable=True)
    email_verified: Mapped[bool] = mapped_column(Boolean, default=False, server_default="false", nullable=False)
    display_name: Mapped[str | None] = mapped_column(String(200), nullable=True)
    profile_image: Mapped[str | None] = mapped_column(Text, nullable=True)
    preferred_language: Mapped[str | None] = mapped_column(String(64), nullable=True)
    onboarding_completed: Mapped[bool] = mapped_column(Boolean, default=False, server_default="false", nullable=False)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True, server_default="true", nullable=False)
    last_login_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    last_logout_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)

    preferences: Mapped["UserPreferences | None"] = relationship(
        back_populates="user", uselist=False, cascade="all, delete-orphan"
    )
    search_history: Mapped[list["SearchHistory"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    listening_history: Mapped[list["ListeningHistory"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    playback_events: Mapped[list["PlaybackEvent"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    library_songs: Mapped[list["UserLibrary"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    saved_albums: Mapped[list["SavedAlbum"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    saved_artists: Mapped[list["SavedArtist"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    saved_playlists: Mapped[list["SavedPlaylist"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    user_playlists: Mapped[list["UserPlaylist"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
    recommendation_interactions: Mapped[list["RecommendationInteraction"]] = relationship(
        back_populates="user", cascade="all, delete-orphan"
    )
