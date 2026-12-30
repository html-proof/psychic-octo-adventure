from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db_session
from app.core.deps import get_current_user
from app.models.user import User
from app.schemas.user import (
    OnboardingArtistOption,
    OnboardingCompleteRequest,
    OnboardingCompleteResponse,
    OnboardingGenreOption,
    OnboardingLanguageOption,
)
from app.services.user_service import UserService

router = APIRouter(prefix="/onboarding", tags=["Onboarding"])


@router.get(
    "/languages",
    response_model=list[OnboardingLanguageOption],
    summary="List supported music languages for onboarding",
)
async def list_languages(session: AsyncSession = Depends(get_db_session)) -> list[OnboardingLanguageOption]:
    return UserService(session).get_onboarding_languages()


@router.get(
    "/genres",
    response_model=list[OnboardingGenreOption],
    summary="List supported genres for onboarding",
)
async def list_genres(session: AsyncSession = Depends(get_db_session)) -> list[OnboardingGenreOption]:
    return UserService(session).get_onboarding_genres()


@router.get(
    "/artists",
    response_model=list[OnboardingArtistOption],
    summary="List curated artists for onboarding (filterable by language/genre)",
)
async def list_artists(
    language: str | None = Query(default=None, max_length=64),
    genre: str | None = Query(default=None, max_length=64),
    session: AsyncSession = Depends(get_db_session),
) -> list[OnboardingArtistOption]:
    return UserService(session).get_onboarding_artists(language=language, genre=genre)


@router.post(
    "/complete",
    response_model=OnboardingCompleteResponse,
    summary="Save onboarding selections and mark onboarding complete",
)
async def complete_onboarding(
    payload: OnboardingCompleteRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> OnboardingCompleteResponse:
    return await UserService(session).complete_onboarding(current_user, payload)
