from fastapi import APIRouter, Depends, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db_session
from app.core.deps import get_current_user
from app.models.user import User
from app.schemas.recommendation import (
    RecommendationFeedResponse,
    RecommendationInteractionRequest,
    RecommendationInteractionResponse,
)
from app.services.recommendation_service import RecommendationService

router = APIRouter(prefix="/recommendations", tags=["Personalized Recommendations"])


@router.get(
    "",
    response_model=RecommendationFeedResponse,
    summary="Get personalized multi-category rule-based music recommendations",
)
async def get_recommendations(
    limit: int = Query(default=10, ge=1, le=50),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> RecommendationFeedResponse:
    return await RecommendationService(session).get_recommendations(current_user, limit_per_section=limit)


@router.post(
    "/interactions",
    response_model=RecommendationInteractionResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Record user interaction with a recommended song",
)
async def log_recommendation_interaction(
    payload: RecommendationInteractionRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> RecommendationInteractionResponse:
    return await RecommendationService(session).record_interaction(current_user.id, payload)
