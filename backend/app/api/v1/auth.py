from typing import Annotated

from fastapi import APIRouter, Body, Depends, Header, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings, get_settings
from app.core.database import get_db_session
from app.core.deps import extract_bearer_token, get_current_user, get_verifier
from app.core.exceptions import AuthenticationError
from app.core.firebase import FirebaseTokenVerifier
from app.models.user import User
from app.schemas.auth import (
    AccountDeletionResponse,
    AuthUserSummary,
    FirebaseAuthRequest,
    FirebaseAuthResponse,
    LogoutResponse,
)
from app.services.firebase_auth_service import FirebaseAuthService

router = APIRouter(prefix="/auth", tags=["Authentication (Firebase)"])


@router.post(
    "/firebase",
    response_model=FirebaseAuthResponse,
    status_code=status.HTTP_200_OK,
    summary="Verify Firebase ID token (Continue with Google) and create/login user",
)
async def authenticate_with_firebase(
    payload: FirebaseAuthRequest | None = Body(default=None),
    authorization: Annotated[str | None, Header(alias="Authorization")] = None,
    session: AsyncSession = Depends(get_db_session),
    verifier: FirebaseTokenVerifier = Depends(get_verifier),
    settings: Settings = Depends(get_settings),
) -> FirebaseAuthResponse:
    token = extract_bearer_token(authorization) if authorization else None
    if not token and payload is not None:
        token = payload.id_token
    if not token:
        raise AuthenticationError(
            "Provide the Firebase ID token via Authorization: Bearer <token> header or request body.",
            error_code="token_missing",
        )
    service = FirebaseAuthService(session, verifier, settings)
    return await service.authenticate_firebase_token(token, check_revoked=True)


@router.get(
    "/me",
    response_model=AuthUserSummary,
    summary="Get the currently authenticated user profile",
)
async def get_authenticated_me(
    current_user: User = Depends(get_current_user),
) -> AuthUserSummary:
    return AuthUserSummary.model_validate(current_user)


@router.post(
    "/logout",
    response_model=LogoutResponse,
    summary="Logout user and revoke Firebase refresh tokens",
)
async def logout(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    verifier: FirebaseTokenVerifier = Depends(get_verifier),
    settings: Settings = Depends(get_settings),
) -> LogoutResponse:
    service = FirebaseAuthService(session, verifier, settings)
    return await service.logout(current_user)


@router.delete(
    "/account",
    response_model=AccountDeletionResponse,
    summary="Delete authenticated user account from PostgreSQL and Firebase Auth",
)
async def delete_account(
    current_user: User = Depends(get_current_user),
    session: AsyncSession = Depends(get_db_session),
    verifier: FirebaseTokenVerifier = Depends(get_verifier),
    settings: Settings = Depends(get_settings),
) -> AccountDeletionResponse:
    service = FirebaseAuthService(session, verifier, settings)
    return await service.delete_account(current_user)
