from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict

from app.schemas.playback import PlaybackSongSummary


class SearchHistoryItem(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    search_query: str
    search_type: str
    results_count: int
    searched_at: datetime


class ListeningHistoryItem(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    playback_session_id: UUID
    song_id: UUID
    song: PlaybackSongSummary
    started_at: datetime
    last_position_seconds: float
    total_listened_seconds: float
    completion_percentage: float
    completed: bool
    skipped: bool
    playback_state: str
    updated_at: datetime


class MostPlayedItem(BaseModel):
    song: PlaybackSongSummary
    play_count: int
    completed_count: int
    total_listened_seconds: float
    last_played_at: datetime
