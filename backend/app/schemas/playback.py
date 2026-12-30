from datetime import datetime
from typing import Any, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

PlaybackEventType = Literal[
    "play",
    "pause",
    "resume",
    "seek",
    "skip",
    "next",
    "previous",
    "completed",
    "stopped",
]


class PlaybackStartRequest(BaseModel):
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
    initial_position_seconds: float = Field(default=0.0, ge=0.0, le=86400.0)
    device_type: str | None = Field(default=None, max_length=64)
    idempotency_key: str = Field(min_length=4, max_length=128)
    metadata: dict[str, Any] = Field(default_factory=dict)


class PlaybackEventRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    playback_session_id: UUID
    event_type: PlaybackEventType
    position_seconds: float = Field(ge=0.0, le=86400.0)
    device_type: str | None = Field(default=None, max_length=64)
    idempotency_key: str = Field(min_length=4, max_length=128)
    occurred_at: datetime | None = None
    metadata: dict[str, Any] = Field(default_factory=dict)


class PlaybackProgressRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    playback_session_id: UUID
    position_seconds: float = Field(ge=0.0, le=86400.0)
    # Optional client-reported hint; server strictly validates & never blindly trusts it.
    reported_listened_delta_seconds: float | None = Field(default=None, ge=0.0, le=86400.0)
    device_type: str | None = Field(default=None, max_length=64)
    idempotency_key: str | None = Field(default=None, min_length=4, max_length=128)


class PlaybackCompleteRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    playback_session_id: UUID
    position_seconds: float = Field(ge=0.0, le=86400.0)
    device_type: str | None = Field(default=None, max_length=64)
    idempotency_key: str = Field(min_length=4, max_length=128)
    metadata: dict[str, Any] = Field(default_factory=dict)


class PlaybackSongSummary(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    provider: str
    provider_song_id: str
    title: str
    artist_name: str | None
    album_name: str | None
    language: str | None
    genre: str | None
    duration: int | None
    artwork_url: str | None


class PlaybackSessionResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    history_id: UUID
    playback_session_id: UUID
    user_id: UUID
    song_id: UUID
    started_at: datetime
    last_position_seconds: float
    total_listened_seconds: float
    completion_percentage: float
    completed: bool
    skipped: bool
    playback_state: str
    device_type: str | None
    updated_at: datetime
    duplicate_event_ignored: bool = False
    song: PlaybackSongSummary | None = None


class PlaybackEventResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    playback_session_id: UUID
    song_id: UUID
    event_type: str
    position_seconds: float
    occurred_at: datetime
    device_type: str | None
    metadata: dict[str, Any]
    idempotency_key: str


class PlaybackReconstructionResponse(BaseModel):
    playback_session_id: UUID
    user_id: UUID
    song_id: UUID
    event_count: int
    reconstructed_state: str
    reconstructed_position_seconds: float
    reconstructed_listened_seconds: float
    reconstructed_paused_seconds: float
    completed: bool
    skipped: bool
    events: list[PlaybackEventResponse]


class ContinueListeningItem(BaseModel):
    history_id: UUID
    playback_session_id: UUID
    song: PlaybackSongSummary
    last_position_seconds: float
    total_listened_seconds: float
    completion_percentage: float
    playback_state: str
    updated_at: datetime
