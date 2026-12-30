from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

from app.schemas.playback import PlaybackSongSummary


class SaveSongRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    song_id: UUID | None = None
    provider: str = Field(default="gaana", min_length=1, max_length=32)
    provider_song_id: str | None = Field(default=None, min_length=1, max_length=200)
    title: str | None = Field(default=None, min_length=1, max_length=500)
    artist_name: str | None = Field(default=None, max_length=500)
    album_name: str | None = Field(default=None, max_length=500)
    album_id: str | None = Field(default=None, max_length=200)
    language: str | None = Field(default=None, max_length=64)
    genre: str | None = Field(default=None, max_length=256)
    duration_seconds: int | None = Field(default=None, ge=0, le=86400)
    artwork_url: str | None = Field(default=None, max_length=2048)
    is_favorite: bool = True


class SavedSongResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    song_id: UUID
    is_favorite: bool
    added_at: datetime
    song: PlaybackSongSummary


class SaveAlbumRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    provider: str = Field(default="gaana", min_length=1, max_length=32)
    provider_album_id: str = Field(min_length=1, max_length=200)
    title: str = Field(min_length=1, max_length=500)
    artist_name: str | None = Field(default=None, max_length=500)
    artwork_url: str | None = Field(default=None, max_length=2048)
    metadata: dict[str, Any] = Field(default_factory=dict)


class SavedAlbumResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    provider: str
    provider_album_id: str
    title: str
    artist_name: str | None
    artwork_url: str | None
    added_at: datetime


class SaveArtistRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    provider: str = Field(default="gaana", min_length=1, max_length=32)
    provider_artist_id: str = Field(min_length=1, max_length=200)
    name: str = Field(min_length=1, max_length=500)
    artwork_url: str | None = Field(default=None, max_length=2048)
    metadata: dict[str, Any] = Field(default_factory=dict)


class SavedArtistResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    provider: str
    provider_artist_id: str
    name: str
    artwork_url: str | None
    added_at: datetime


class SavePlaylistRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    provider: str = Field(default="gaana", min_length=1, max_length=32)
    provider_playlist_id: str = Field(min_length=1, max_length=200)
    title: str = Field(min_length=1, max_length=500)
    artwork_url: str | None = Field(default=None, max_length=2048)
    metadata: dict[str, Any] = Field(default_factory=dict)


class SavedPlaylistResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    provider: str
    provider_playlist_id: str
    title: str
    artwork_url: str | None
    added_at: datetime


class CreateUserPlaylistRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=200)
    description: str | None = Field(default=None, max_length=2000)
    is_public: bool = False


class AddPlaylistSongRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    song_id: UUID


class UserPlaylistResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    name: str
    description: str | None
    is_public: bool
    song_count: int = 0
    songs: list[PlaybackSongSummary] = Field(default_factory=list)
    created_at: datetime
    updated_at: datetime
