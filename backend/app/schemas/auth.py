from datetime import datetime
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class FirebaseAuthRequest(BaseModel):
    """
    Request payload for Firebase authentication.
    Identity claims are NEVER accepted from the request body; only the ID token is accepted
    (either here or in the `Authorization: Bearer <token>` header).
    """

    model_config = ConfigDict(extra="forbid")

    id_token: str | None = Field(default=None, min_length=1, max_length=8192)


class AuthUserSummary(BaseModel):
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


class FirebaseAuthResponse(BaseModel):
    authenticated: bool = True
    is_new_user: bool
    onboarding_required: bool
    auth_provider: str = "firebase"
    sign_in_provider: str | None = None
    user: AuthUserSummary


class LogoutResponse(BaseModel):
    logged_out: bool = True
    firebase_tokens_revoked: bool
    message: str


class AccountDeletionResponse(BaseModel):
    deleted: bool = True
    firebase_user_deleted: bool
    message: str
    retention_policy: str
