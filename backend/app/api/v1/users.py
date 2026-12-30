from fastapi import APIRouter, Depends
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings, get_settings
from app.core.database import get_db_session
from app.core.deps import get_current_user, get_verifier
from app.core.firebase import FirebaseTokenVerifier
from app.models.user import User
from app.schemas.auth import AccountDeletionResponse
from app.schemas.user import (
    UserPreferencesResponse,
    UserPreferencesUpdateRequest,
    UserProfileResponse,
    UserStatsResponse,
    UserUpdateRequest,
)
from app.services.firebase_auth_service import FirebaseAuthService
from app.services.user_service import UserService

router = APIRouter(prefix="/users", tags=["Users & Preferences"])


@router.get("/me", response_model=UserProfileResponse, summary="Get current user profile")
async def get_me(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserProfileResponse:
    return await UserService(session).get_profile(current_user)


@router.put("/me", response_model=UserProfileResponse, summary="Update current user profile")
async def update_me(
    payload: UserUpdateRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserProfileResponse:
    return await UserService(session).update_profile(current_user, payload)


@router.get("/me/stats", response_model=UserStatsResponse, summary="Get current user listening stats")
async def get_my_stats(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserStatsResponse:
    return await UserService(session).get_stats(current_user.id)


@router.get(
    "/me/preferences",
    response_model=UserPreferencesResponse,
    summary="Get current user onboarding and music preferences",
)
async def get_my_preferences(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserPreferencesResponse:
    return await UserService(session).get_preferences(current_user)


@router.put(
    "/me/preferences",
    response_model=UserPreferencesResponse,
    summary="Update current user music preferences",
)
async def update_my_preferences(
    payload: UserPreferencesUpdateRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> UserPreferencesResponse:
    return await UserService(session).update_preferences(current_user, payload)


@router.delete(
    "/me",
    response_model=AccountDeletionResponse,
    summary="Delete current user account and associated data",
)
async def delete_me(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    verifier: FirebaseTokenVerifier = Depends(get_verifier),
    settings: Settings = Depends(get_settings),
) -> AccountDeletionResponse:
    return await FirebaseAuthService(session, verifier, settings).delete_account(current_user)
