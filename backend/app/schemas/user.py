from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class PreferredArtist(BaseModel):
    id: str | None = Field(default=None, max_length=200)
    seokey: str | None = Field(default=None, max_length=200)
    name: str = Field(min_length=1, max_length=200)


class UserProfileResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    firebase_uid: str
    email: str | None
    email_verified: bool
    display_name: str | None
    profile_image: str | None
    preferred_language: str | None
    onboarding_completed: bool
    is_active: bool
    created_at: datetime
    updated_at: datetime
    last_login_at: datetime | None


class UserUpdateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    display_name: str | None = Field(default=None, min_length=1, max_length=200)
    profile_image: str | None = Field(default=None, max_length=2048)
    preferred_language: str | None = Field(default=None, min_length=1, max_length=64)


class UserPreferencesResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    user_id: UUID
    preferred_languages: list[str]
    preferred_artists: list[PreferredArtist]
    preferred_genres: list[str]
    created_at: datetime
    updated_at: datetime


class UserPreferencesUpdateRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    preferred_languages: list[str] = Field(default_factory=list, max_length=20)
    preferred_artists: list[PreferredArtist] = Field(default_factory=list, max_length=50)
    preferred_genres: list[str] = Field(default_factory=list, max_length=30)


class OnboardingLanguageOption(BaseModel):
    code: str
    name: str


class OnboardingGenreOption(BaseModel):
    slug: str
    name: str


class OnboardingArtistOption(BaseModel):
    id: str
    seokey: str
    name: str
    language: str
    genre: str
    artwork_url: str | None = None


class OnboardingCompleteRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    preferred_languages: list[str] = Field(min_length=1, max_length=20)
    preferred_genres: list[str] = Field(default_factory=list, max_length=30)
    preferred_artists: list[PreferredArtist] = Field(default_factory=list, max_length=50)


class OnboardingCompleteResponse(BaseModel):
    onboarding_completed: bool = True
    preferred_language: str | None
    preferences: UserPreferencesResponse


class UserStatsResponse(BaseModel):
    user_id: UUID
    total_plays: int
    completed_plays: int
    skipped_plays: int
    unique_songs_played: int
    total_listening_seconds: float
    total_searches: int
    favorite_songs_count: int
    saved_albums_count: int
    saved_artists_count: int
    saved_playlists_count: int
    custom_playlists_count: int
    top_languages: list[dict]
    top_artists: list[dict]
