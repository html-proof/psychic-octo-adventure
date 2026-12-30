from uuid import UUID

from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db_session
from app.core.deps import get_current_user
from app.models.user import User
from app.schemas.common import MessageResponse, PaginatedResponse
from app.schemas.history import ListeningHistoryItem, MostPlayedItem, SearchHistoryItem
from app.services.history_service import HistoryService

router = APIRouter(prefix="/history", tags=["Search & Listening History"])


@router.get(
    "/search",
    response_model=PaginatedResponse[SearchHistoryItem],
    summary="Get authenticated user's search history",
)
async def get_search_history(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[SearchHistoryItem]:
    return await HistoryService(session).get_search_history(current_user.id, page=page, page_size=page_size)


@router.get(
    "/listening",
    response_model=PaginatedResponse[ListeningHistoryItem],
    summary="Get authenticated user's listening sessions",
)
async def get_listening_history(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[ListeningHistoryItem]:
    return await HistoryService(session).get_listening_history(current_user.id, page=page, page_size=page_size)


@router.get(
    "/recently-played",
    response_model=PaginatedResponse[ListeningHistoryItem],
    summary="Get authenticated user's distinct recently played songs",
)
async def get_recently_played(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[ListeningHistoryItem]:
    return await HistoryService(session).get_recently_played(current_user.id, page=page, page_size=page_size)


@router.get(
    "/most-played",
    response_model=PaginatedResponse[MostPlayedItem],
    summary="Get authenticated user's most played songs",
)
async def get_most_played(
    page: int = Query(default=1, ge=1, le=500),
    page_size: int = Query(default=20, ge=1, le=100),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> PaginatedResponse[MostPlayedItem]:
    return await HistoryService(session).get_most_played(current_user.id, page=page, page_size=page_size)


@router.delete(
    "/search",
    response_model=MessageResponse,
    summary="Clear all search history for the authenticated user",
)
async def clear_search_history(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await HistoryService(session).clear_search_history(current_user.id)


@router.delete(
    "/listening",
    response_model=MessageResponse,
    summary="Clear all listening history for the authenticated user",
)
async def clear_listening_history(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await HistoryService(session).clear_listening_history(current_user.id)


@router.delete(
    "/{history_id}",
    response_model=MessageResponse,
    summary="Delete an individual search or listening history item owned by the user",
)
async def delete_history_item(
    history_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> MessageResponse:
    return await HistoryService(session).delete_history_item(current_user.id, history_id)
