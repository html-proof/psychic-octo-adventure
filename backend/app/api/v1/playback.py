from uuid import UUID

from fastapi import APIRouter, Depends, Query, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings, get_settings
from app.core.database import get_db_session
from app.core.deps import get_current_user
from app.models.user import User
from app.schemas.playback import (
    ContinueListeningItem,
    PlaybackCompleteRequest,
    PlaybackEventRequest,
    PlaybackProgressRequest,
    PlaybackReconstructionResponse,
    PlaybackSessionResponse,
    PlaybackStartRequest,
)
from app.services.playback_service import PlaybackService

router = APIRouter(prefix="/playback", tags=["Playback Tracking"])


@router.post(
    "/start",
    response_model=PlaybackSessionResponse,
    status_code=status.HTTP_201_CREATED,
    summary="Start a new playback session and record initial play event",
)
async def start_playback(
    payload: PlaybackStartRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
) -> PlaybackSessionResponse:
    return await PlaybackService(session, settings).start_playback(current_user.id, payload)


@router.post(
    "/event",
    response_model=PlaybackSessionResponse,
    summary="Record a playback lifecycle event (pause, resume, seek, skip, next, previous, stopped, completed)",
)
async def record_playback_event(
    payload: PlaybackEventRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
) -> PlaybackSessionResponse:
    return await PlaybackService(session, settings).record_event(current_user.id, payload)


@router.post(
    "/progress",
    response_model=PlaybackSessionResponse,
    summary="Update playback position with server-validated elapsed listening duration",
)
async def update_playback_progress(
    payload: PlaybackProgressRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
) -> PlaybackSessionResponse:
    return await PlaybackService(session, settings).update_progress(current_user.id, payload)


@router.post(
    "/complete",
    response_model=PlaybackSessionResponse,
    summary="Mark a playback session as completed",
)
async def complete_playback(
    payload: PlaybackCompleteRequest,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
) -> PlaybackSessionResponse:
    return await PlaybackService(session, settings).complete_playback(current_user.id, payload)


@router.get(
    "/continue-listening",
    response_model=list[ContinueListeningItem],
    summary="List unfinished songs the user can resume listening to",
)
async def continue_listening(
    limit: int = Query(default=20, ge=1, le=50),
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
) -> list[ContinueListeningItem]:
    return await PlaybackService(session, settings).get_continue_listening(current_user.id, limit=limit)


@router.get(
    "/sessions/{playback_session_id}",
    response_model=PlaybackReconstructionResponse,
    summary="Reconstruct full playback session timeline from stored playback events",
)
async def reconstruct_playback_session(
    playback_session_id: UUID,
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
) -> PlaybackReconstructionResponse:
    return await PlaybackService(session, settings).reconstruct_session(current_user.id, playback_session_id)
