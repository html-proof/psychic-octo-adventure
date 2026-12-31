from typing import Annotated

from fastapi import Depends, Header, Request
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings, get_settings
from app.core.database import get_db_session
from app.core.exceptions import AuthenticationError
from app.core.firebase import FirebaseIdentity, FirebaseTokenVerifier, get_firebase_verifier
from app.integrations.gaanapy_client import GaanaPyClient
from app.models.user import User
from app.services.firebase_auth_service import FirebaseAuthService


def extract_bearer_token(authorization: str | None) -> str | None:
    if not authorization:
        return None
    parts = authorization.strip().split(" ", 1)
    if len(parts) != 2 or parts[0].lower() != "bearer":
        raise AuthenticationError("Authorization header must use Bearer scheme.", error_code="token_invalid")
    token = parts[1].strip()
    if not token:
        raise AuthenticationError("Missing Bearer token.", error_code="token_missing")
    return token


def get_gaanapy_client(request: Request) -> GaanaPyClient:
    client = getattr(request.app.state, "gaanapy_client", None)
    if client is None:
        cfg = get_settings()
        client = GaanaPyClient(
            provider=cfg.gaanapy_default_provider,
            timeout_seconds=cfg.gaanapy_timeout_seconds,
            region=cfg.default_region,
            default_language=cfg.default_language,
            regional_languages=cfg.indian_language_set,
        )
        request.app.state.gaanapy_client = client
    return client


def get_verifier(request: Request) -> FirebaseTokenVerifier:
    verifier = getattr(request.app.state, "firebase_verifier", None)
    if verifier is None:
        return get_firebase_verifier()
    return verifier


async def get_current_user_and_identity(
    authorization: Annotated[str | None, Header(alias="Authorization")] = None,
    session: AsyncSession = Depends(get_db_session),
    verifier: FirebaseTokenVerifier = Depends(get_verifier),
    settings: Settings = Depends(get_settings),
) -> tuple[User, FirebaseIdentity]:
    token = extract_bearer_token(authorization)
    if not token:
        raise AuthenticationError("Authentication required.", error_code="token_missing")
    service = FirebaseAuthService(session, verifier, settings)
    return await service.resolve_authenticated_user(token)


async def get_current_user(
    pair: tuple[User, FirebaseIdentity] = Depends(get_current_user_and_identity),
) -> User:
    return pair[0]


async def get_optional_user(
    authorization: Annotated[str | None, Header(alias="Authorization")] = None,
    session: AsyncSession = Depends(get_db_session),
    verifier: FirebaseTokenVerifier = Depends(get_verifier),
    settings: Settings = Depends(get_settings),
) -> User | None:
    if not authorization:
        return None
    token = extract_bearer_token(authorization)
    if not token:
        return None
    service = FirebaseAuthService(session, verifier, settings)
    user, _ = await service.resolve_authenticated_user(token)
    return user
