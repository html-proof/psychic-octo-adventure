import uuid
from datetime import datetime
from typing import TYPE_CHECKING, Any

from sqlalchemy import (
    Boolean,
    DateTime,
    ForeignKey,
    Index,
    Integer,
    String,
    Text,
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


class UserLibrary(UUIDPrimaryKeyMixin, Base):
    """Saved/favorite songs per user."""

    __tablename__ = "user_library"
    __table_args__ = (
        UniqueConstraint("user_id", "song_id", name="uq_user_library_user_song"),
        Index("ix_user_library_user_favorite", "user_id", "is_favorite"),
        Index("ix_user_library_user_added", "user_id", "added_at"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    song_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("songs.id", ondelete="CASCADE"), nullable=False
    )
    is_favorite: Mapped[bool] = mapped_column(Boolean, default=True, server_default="true", nullable=False)
    added_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    user: Mapped["User"] = relationship(back_populates="library_songs")
    song: Mapped["Song"] = relationship()


class SavedAlbum(UUIDPrimaryKeyMixin, Base):
    __tablename__ = "saved_albums"
    __table_args__ = (
        UniqueConstraint("user_id", "provider", "provider_album_id", name="uq_saved_albums_user_provider_id"),
        Index("ix_saved_albums_user_added", "user_id", "added_at"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    provider: Mapped[str] = mapped_column(String(32), nullable=False, default="gaana")
    provider_album_id: Mapped[str] = mapped_column(String(200), nullable=False)
    title: Mapped[str] = mapped_column(String(500), nullable=False)
    artist_name: Mapped[str | None] = mapped_column(String(500), nullable=True)
    artwork_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    album_metadata: Mapped[dict[str, Any]] = mapped_column(
        "metadata", JSONB, default=dict, server_default="{}", nullable=False
    )
    added_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    user: Mapped["User"] = relationship(back_populates="saved_albums")


class SavedArtist(UUIDPrimaryKeyMixin, Base):
    __tablename__ = "saved_artists"
    __table_args__ = (
        UniqueConstraint("user_id", "provider", "provider_artist_id", name="uq_saved_artists_user_provider_id"),
        Index("ix_saved_artists_user_added", "user_id", "added_at"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    provider: Mapped[str] = mapped_column(String(32), nullable=False, default="gaana")
    provider_artist_id: Mapped[str] = mapped_column(String(200), nullable=False)
    name: Mapped[str] = mapped_column(String(500), nullable=False)
    artwork_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    artist_metadata: Mapped[dict[str, Any]] = mapped_column(
        "metadata", JSONB, default=dict, server_default="{}", nullable=False
    )
    added_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    user: Mapped["User"] = relationship(back_populates="saved_artists")


class SavedPlaylist(UUIDPrimaryKeyMixin, Base):
    __tablename__ = "saved_playlists"
    __table_args__ = (
        UniqueConstraint(
            "user_id", "provider", "provider_playlist_id", name="uq_saved_playlists_user_provider_id"
        ),
        Index("ix_saved_playlists_user_added", "user_id", "added_at"),
    )

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    provider: Mapped[str] = mapped_column(String(32), nullable=False, default="gaana")
    provider_playlist_id: Mapped[str] = mapped_column(String(200), nullable=False)
    title: Mapped[str] = mapped_column(String(500), nullable=False)
    artwork_url: Mapped[str | None] = mapped_column(Text, nullable=True)
    playlist_metadata: Mapped[dict[str, Any]] = mapped_column(
        "metadata", JSONB, default=dict, server_default="{}", nullable=False
    )
    added_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    user: Mapped["User"] = relationship(back_populates="saved_playlists")


class UserPlaylist(UUIDPrimaryKeyMixin, UTCTimestampMixin, Base):
    """User-created custom playlists stored in PostgreSQL."""

    __tablename__ = "user_playlists"
    __table_args__ = (Index("ix_user_playlists_user_id", "user_id"),)

    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), nullable=False
    )
    name: Mapped[str] = mapped_column(String(200), nullable=False)
    description: Mapped[str | None] = mapped_column(Text, nullable=True)
    is_public: Mapped[bool] = mapped_column(Boolean, default=False, server_default="false", nullable=False)

    user: Mapped["User"] = relationship(back_populates="user_playlists")
    items: Mapped[list["UserPlaylistSong"]] = relationship(
        back_populates="playlist", cascade="all, delete-orphan", order_by="UserPlaylistSong.position"
    )


class UserPlaylistSong(UUIDPrimaryKeyMixin, Base):
    __tablename__ = "user_playlist_songs"
    __table_args__ = (
        UniqueConstraint("playlist_id", "song_id", name="uq_user_playlist_songs_playlist_song"),
        Index("ix_user_playlist_songs_playlist_position", "playlist_id", "position"),
    )

    playlist_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("user_playlists.id", ondelete="CASCADE"), nullable=False
    )
    song_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("songs.id", ondelete="CASCADE"), nullable=False
    )
    position: Mapped[int] = mapped_column(Integer, nullable=False, default=0, server_default="0")
    added_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utc_now, server_default=func.now(), nullable=False
    )

    playlist: Mapped["UserPlaylist"] = relationship(back_populates="items")
    song: Mapped["Song"] = relationship()
