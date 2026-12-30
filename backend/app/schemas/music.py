from typing import Any
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class ArtworkUrls(BaseModel):
    large: str | None = None
    medium: str | None = None
    small: str | None = None


class StreamUrls(BaseModel):
    very_high_quality: str | None = None
    high_quality: str | None = None
    medium_quality: str | None = None
    low_quality: str | None = None


class NormalizedSong(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID | None = None
    provider: str = "gaana"
    provider_song_id: str
    track_id: str | None = None
    title: str
    artist_name: str | None = None
    artist_ids: str | None = None
    artist_seokeys: str | None = None
    album_name: str | None = None
    album_id: str | None = None
    album_seokey: str | None = None
    language: str | None = None
    genre: str | None = None
    duration_seconds: int | None = None
    is_explicit: bool = False
    release_date: str | None = None
    play_count: str | int | None = None
    artwork_url: str | None = None
    artwork: ArtworkUrls = Field(default_factory=ArtworkUrls)
    stream_urls: StreamUrls = Field(default_factory=StreamUrls)
    song_url: str | None = None
    metadata: dict[str, Any] = Field(default_factory=dict)


class NormalizedAlbum(BaseModel):
    provider: str = "gaana"
    provider_album_id: str
    album_id: str | None = None
    title: str
    artist_name: str | None = None
    artist_ids: str | None = None
    artist_seokeys: str | None = None
    language: str | None = None
    label: str | None = None
    duration_seconds: int | None = None
    track_count: int | None = None
    release_date: str | None = None
    artwork_url: str | None = None
    artwork: ArtworkUrls = Field(default_factory=ArtworkUrls)
    album_url: str | None = None
    tracks: list[NormalizedSong] = Field(default_factory=list)


class NormalizedArtist(BaseModel):
    provider: str = "gaana"
    provider_artist_id: str
    artist_id: str | None = None
    name: str
    song_count: str | int | None = None
    album_count: str | int | None = None
    favorite_count: str | int | None = None
    artwork_url: str | None = None
    artwork: ArtworkUrls = Field(default_factory=ArtworkUrls)
    artist_url: str | None = None
    top_tracks: list[NormalizedSong] = Field(default_factory=list)
    total_tracks: int | None = None


class NormalizedPlaylist(BaseModel):
    provider: str = "gaana"
    provider_playlist_id: str
    title: str | None = None
    playlist_url: str | None = None
    artwork_url: str | None = None
    track_count: int
    tracks: list[NormalizedSong] = Field(default_factory=list)


class MusicSearchResponse(BaseModel):
    query: str
    search_type: str
    page: int
    page_size: int
    total: int
    has_next: bool
    songs: list[NormalizedSong] = Field(default_factory=list)
    albums: list[NormalizedAlbum] = Field(default_factory=list)
    artists: list[NormalizedArtist] = Field(default_factory=list)


class NewReleasesResponse(BaseModel):
    language: str
    page: int
    page_size: int
    tracks: list[NormalizedSong] = Field(default_factory=list)
    albums: list[NormalizedAlbum] = Field(default_factory=list)
