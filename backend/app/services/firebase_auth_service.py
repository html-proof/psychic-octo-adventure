from datetime import timezone

from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings, get_settings
from app.core.exceptions import AuthenticationError
from app.core.firebase import FirebaseIdentity, FirebaseTokenVerifier
from app.models.user import User
from app.repositories.user_repository import UserRepository
from app.schemas.auth import (
    AccountDeletionResponse,
    AuthUserSummary,
    FirebaseAuthResponse,
    LogoutResponse,
)

RETENTION_POLICY_SUMMARY = (
    "All user-identifying profile fields, preferences, search history, listening history, "
    "playback events, saved library records, custom playlists, and recommendation interactions "
    "are permanently deleted from PostgreSQL upon account deletion. Shared non-personal song "
    "catalog metadata rows are retained."
)


class FirebaseAuthService:
    def __init__(
        self,
        session: AsyncSession,
        verifier: FirebaseTokenVerifier,
        settings: Settings | None = None,
    ) -> None:
        self.session = session
        self.verifier = verifier
        self.settings = settings or get_settings()
        self.user_repo = UserRepository(session)

    def _enforce_logout_cutoff(self, user: User, identity: FirebaseIdentity) -> None:
        if not self.settings.enforce_logout_token_cutoff:
            return
        if user.last_logout_at is None or identity.issued_at is None:
            return
        logout_ts = user.last_logout_at.astimezone(timezone.utc)
        issued_ts = identity.issued_at.astimezone(timezone.utc)
        # Subtract 1 second leeway only for identical-second clock edge; tokens issued strictly before logout are rejected.
        if issued_ts < logout_ts:
            raise AuthenticationError(
                "Session has been logged out. Please sign in again.",
                error_code="token_revoked",
            )

    async def authenticate_firebase_token(
        self, id_token: str, *, check_revoked: bool = True
    ) -> FirebaseAuthResponse:
        identity = self.verifier.verify_id_token(id_token, check_revoked=check_revoked)
        user, is_new_user = await self.user_repo.upsert_firebase_user(
            firebase_uid=identity.firebase_uid,
            email=identity.email,
            email_verified=identity.email_verified,
            display_name=identity.display_name,
            profile_image=identity.profile_image,
        )
        if not user.is_active:
            await self.session.commit()
            raise AuthenticationError(
                "This user account is disabled.",
                error_code="user_disabled",
            )
        if not is_new_user:
            self._enforce_logout_cutoff(user, identity)
        await self.session.commit()
        await self.session.refresh(user)
        return FirebaseAuthResponse(
            authenticated=True,
            is_new_user=is_new_user,
            onboarding_required=not user.onboarding_completed,
            auth_provider="firebase",
            sign_in_provider=identity.provider_id,
            user=AuthUserSummary.model_validate(user),
        )

    async def resolve_authenticated_user(self, id_token: str) -> tuple[User, FirebaseIdentity]:
        identity = self.verifier.verify_id_token(id_token)
        user = await self.user_repo.get_by_firebase_uid(identity.firebase_uid)
        if user is None:
            user, _ = await self.user_repo.upsert_firebase_user(
                firebase_uid=identity.firebase_uid,
                email=identity.email,
                email_verified=identity.email_verified,
                display_name=identity.display_name,
                profile_image=identity.profile_image,
            )
            await self.session.commit()
            await self.session.refresh(user)
        if not user.is_active:
            raise AuthenticationError(
                "This user account is disabled.",
                error_code="user_disabled",
            )
        self._enforce_logout_cutoff(user, identity)
        return user, identity

    async def logout(self, user: User) -> LogoutResponse:
        await self.user_repo.mark_logout(user)
        await self.session.commit()
        revoked = self.verifier.revoke_refresh_tokens(user.firebase_uid)
        return LogoutResponse(
            logged_out=True,
            firebase_tokens_revoked=revoked,
            message=(
                "Logged out and Firebase refresh tokens revoked."
                if revoked
                else "Logged out in application backend. Client must sign out from Firebase SDK."
            ),
        )

    async def delete_account(self, user: User) -> AccountDeletionResponse:
        firebase_uid = user.firebase_uid
        await self.user_repo.delete_user(user)
        await self.session.commit()
        firebase_deleted = self.verifier.delete_user(firebase_uid)
        return AccountDeletionResponse(
            deleted=True,
            firebase_user_deleted=firebase_deleted,
            message="Application account and associated personal data deleted.",
            retention_policy=RETENTION_POLICY_SUMMARY,
        )
