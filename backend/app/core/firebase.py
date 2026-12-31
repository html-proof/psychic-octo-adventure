import base64
import binascii
import json
import logging
import os
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import firebase_admin
from firebase_admin import auth as firebase_auth
from firebase_admin import credentials

from app.core.config import Settings, get_settings
from app.core.exceptions import AuthenticationError, ServiceUnavailableError

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class FirebaseIdentity:
    """Verified identity claims extracted strictly from a Firebase ID token."""

    firebase_uid: str
    email: str | None
    email_verified: bool
    display_name: str | None
    profile_image: str | None
    provider_id: str | None
    project_id: str | None
    issued_at: datetime | None
    expires_at: datetime | None
    raw_claims: dict[str, Any]


class FirebaseTokenVerifier:
    """
    Wraps Firebase Admin SDK initialization and server-side ID token verification.

    Enforces:
    - Cryptographic signature validation via Firebase Admin SDK
    - Expiration, issuer, audience, and project ID validation
    - Optional revocation check (`check_revoked=True`)
    - Fail-closed behavior when credentials are not configured
    """

    def __init__(self, settings: Settings | None = None) -> None:
        self._settings = settings or get_settings()
        self._app: firebase_admin.App | None = None
        self._initialized = False
        self._init_error: str | None = None

    @property
    def is_initialized(self) -> bool:
        return self._initialized and self._app is not None

    @property
    def configured_project_id(self) -> str | None:
        return self._settings.firebase_project_id

    @property
    def status(self) -> str:
        if self.is_initialized:
            return "configured"
        return self._init_error or "not_configured"

    @staticmethod
    def _parse_inline_service_account(raw_value: str) -> dict[str, Any] | None:
        text = raw_value.strip()
        if not text:
            return None
        if not text.startswith("{"):
            try:
                text = base64.b64decode(text, validate=True).decode("utf-8").strip()
            except (binascii.Error, UnicodeDecodeError):
                return None
        if not text.startswith("{"):
            return None
        try:
            parsed = json.loads(text)
            return parsed if isinstance(parsed, dict) else None
        except json.JSONDecodeError:
            return None

    @staticmethod
    def _resolve_credential_file(cred_path: str | None) -> Path | None:
        candidates: list[Path] = []
        if cred_path:
            raw_path = Path(cred_path)
            candidates.append(raw_path)
            if not raw_path.is_absolute():
                candidates.append(Path(__file__).resolve().parents[2] / raw_path)
            # Render mounts Secret Files under /etc/secrets/<filename>
            candidates.append(Path("/etc/secrets") / raw_path.name)
        else:
            candidates.extend(
                [
                    Path("/etc/secrets/serviceAccountKey.json"),
                    Path("/etc/secrets/firebase-service-account.json"),
                    Path(__file__).resolve().parents[2] / "secrets" / "serviceAccountKey.json",
                    Path(__file__).resolve().parents[2] / "secrets" / "firebase-service-account.json",
                ]
            )
        for candidate in candidates:
            try:
                if candidate.is_file():
                    return candidate
            except OSError:
                continue
        return None

    def initialize(self) -> bool:
        """Initialize Firebase Admin SDK once if credentials are available."""
        if self._initialized and self._app is not None:
            return True

        cred_path = self._settings.firebase_credentials_path
        cred_json = self._settings.firebase_credentials_json
        project_id = self._settings.firebase_project_id
        app_name = "music_backend_app"

        # Reuse existing named app if already initialized in process
        try:
            self._app = firebase_admin.get_app(app_name)
            self._initialized = True
            self._init_error = None
            return True
        except ValueError:
            pass

        options: dict[str, Any] = {}
        if project_id:
            options["projectId"] = project_id

        try:
            # 1. Inline JSON or base64 JSON (recommended for Render / cloud env vars)
            inline_source = cred_json or (
                cred_path if cred_path and cred_path.strip().startswith("{") else None
            )
            if inline_source:
                raw_meta = self._parse_inline_service_account(inline_source)
                if raw_meta is None:
                    self._init_error = "invalid_credentials_json"
                    logger.error("FIREBASE_CREDENTIALS_JSON is not valid JSON or base64-encoded JSON.")
                    return False
                if "project_info" in raw_meta and raw_meta.get("type") != "service_account":
                    self._init_error = "wrong_credential_file_type_client_config"
                    logger.error(
                        "FIREBASE_CREDENTIALS_JSON appears to be a client google-services.json file, "
                        "not a Firebase Admin SDK service account JSON (type='service_account')."
                    )
                    return False
                if "projectId" not in options and isinstance(raw_meta.get("project_id"), str):
                    options["projectId"] = raw_meta["project_id"]
                cred = credentials.Certificate(raw_meta)
                self._app = firebase_admin.initialize_app(cred, options=options or None, name=app_name)
                self._initialized = True
                self._init_error = None
                logger.info("Firebase Admin SDK initialized from FIREBASE_CREDENTIALS_JSON.")
                return True

            # 2. Local or Render Secret File (/etc/secrets/...)
            resolved = self._resolve_credential_file(cred_path)
            if resolved is not None:
                try:
                    raw_meta = json.loads(resolved.read_text(encoding="utf-8"))
                except Exception:
                    raw_meta = {}
                if isinstance(raw_meta, dict) and "project_info" in raw_meta and raw_meta.get("type") != "service_account":
                    self._init_error = "wrong_credential_file_type_client_config"
                    logger.error(
                        "FIREBASE_CREDENTIALS_PATH appears to be a client google-services.json file, "
                        "not a Firebase Admin SDK service account JSON (type='service_account')."
                    )
                    return False
                if "projectId" not in options and isinstance(raw_meta, dict) and isinstance(raw_meta.get("project_id"), str):
                    options["projectId"] = raw_meta["project_id"]
                cred = credentials.Certificate(str(resolved))
                self._app = firebase_admin.initialize_app(cred, options=options or None, name=app_name)
                self._initialized = True
                self._init_error = None
                logger.info("Firebase Admin SDK initialized from service account certificate.")
                return True

            if cred_path:
                self._init_error = "credentials_file_missing"
                logger.warning(
                    "FIREBASE_CREDENTIALS_PATH points to a non-existent file. "
                    "Firebase authentication will return 503 until configured."
                )
                return False

            if os.environ.get("GOOGLE_APPLICATION_CREDENTIALS") or os.environ.get("FIREBASE_AUTH_EMULATOR_HOST"):
                cred = credentials.ApplicationDefault()
                self._app = firebase_admin.initialize_app(cred, options=options or None, name=app_name)
                self._initialized = True
                self._init_error = None
                logger.info("Firebase Admin SDK initialized using Application Default Credentials / Emulator.")
                return True

            self._init_error = "credentials_not_configured"
            logger.warning(
                "Firebase Admin SDK credentials are not configured. "
                "Protected endpoints will fail closed with 503 until FIREBASE_CREDENTIALS_PATH, "
                "FIREBASE_CREDENTIALS_JSON, GOOGLE_APPLICATION_CREDENTIALS, or FIREBASE_AUTH_EMULATOR_HOST is set."
            )
            return False
        except Exception as exc:
            self._init_error = f"init_failed:{type(exc).__name__}"
            logger.error("Failed to initialize Firebase Admin SDK: %s", type(exc).__name__)
            return False

    def verify_id_token(self, id_token: str, check_revoked: bool | None = None) -> FirebaseIdentity:
        if not id_token or not id_token.strip():
            raise AuthenticationError("Missing Firebase ID token.", error_code="token_missing")

        if not self.is_initialized:
            raise ServiceUnavailableError(
                "Firebase authentication is not configured on this server.",
                error_code="firebase_not_configured",
            )

        effective_check_revoked = (
            self._settings.firebase_check_revoked if check_revoked is None else check_revoked
        )

        try:
            claims: dict[str, Any] = firebase_auth.verify_id_token(
                id_token.strip(),
                app=self._app,
                check_revoked=effective_check_revoked,
            )
        except firebase_auth.ExpiredIdTokenError:
            raise AuthenticationError("Firebase ID token has expired.", error_code="token_expired")
        except firebase_auth.RevokedIdTokenError:
            raise AuthenticationError("Firebase ID token has been revoked.", error_code="token_revoked")
        except firebase_auth.UserDisabledError:
            raise AuthenticationError("Firebase user account is disabled.", error_code="user_disabled")
        except firebase_auth.CertificateFetchError:
            raise ServiceUnavailableError(
                "Unable to verify authentication token at this time.",
                error_code="firebase_cert_error",
            )
        except firebase_auth.InvalidIdTokenError:
            raise AuthenticationError("Invalid Firebase ID token.", error_code="token_invalid")
        except Exception:
            logger.warning("Unexpected Firebase token verification error.")
            raise AuthenticationError("Invalid Firebase ID token.", error_code="token_invalid")

        # Defense-in-depth validation of audience, issuer, and project ID
        expected_project_id = self._settings.firebase_project_id
        token_aud = claims.get("aud")
        token_iss = claims.get("iss")
        if expected_project_id:
            if token_aud != expected_project_id:
                raise AuthenticationError(
                    "Firebase ID token belongs to a different project.",
                    error_code="token_wrong_project",
                )
            expected_iss = f"https://securetoken.google.com/{expected_project_id}"
            if token_iss != expected_iss:
                raise AuthenticationError(
                    "Firebase ID token issuer is invalid.",
                    error_code="token_invalid_issuer",
                )

        uid = claims.get("uid") or claims.get("sub")
        if not uid or not isinstance(uid, str):
            raise AuthenticationError("Firebase ID token is missing subject UID.", error_code="token_invalid")

        email = claims.get("email")
        email_verified = bool(claims.get("email_verified", False))
        # Reject unverified Google email claims when email is present? Keep optional flag and expose verified email only.
        verified_email = email if (isinstance(email, str) and email_verified) else None

        firebase_claim = claims.get("firebase") if isinstance(claims.get("firebase"), dict) else {}
        provider_id = firebase_claim.get("sign_in_provider")

        iat_raw = claims.get("iat")
        exp_raw = claims.get("exp")
        issued_at = datetime.fromtimestamp(int(iat_raw), tz=timezone.utc) if isinstance(iat_raw, (int, float)) else None
        expires_at = datetime.fromtimestamp(int(exp_raw), tz=timezone.utc) if isinstance(exp_raw, (int, float)) else None

        return FirebaseIdentity(
            firebase_uid=uid,
            email=verified_email,
            email_verified=email_verified,
            display_name=claims.get("name") if isinstance(claims.get("name"), str) else None,
            profile_image=claims.get("picture") if isinstance(claims.get("picture"), str) else None,
            provider_id=provider_id if isinstance(provider_id, str) else None,
            project_id=token_aud if isinstance(token_aud, str) else expected_project_id,
            issued_at=issued_at,
            expires_at=expires_at,
            raw_claims=claims,
        )

    def revoke_refresh_tokens(self, firebase_uid: str) -> bool:
        """Revoke Firebase refresh tokens for a user. Returns True if call succeeded."""
        if not self.is_initialized:
            return False
        try:
            firebase_auth.revoke_refresh_tokens(firebase_uid, app=self._app)
            return True
        except firebase_auth.UserNotFoundError:
            return False
        except Exception as exc:
            logger.warning("Failed to revoke Firebase refresh tokens (%s).", type(exc).__name__)
            return False

    def delete_user(self, firebase_uid: str) -> bool:
        """Delete user from Firebase Authentication. Returns True if deleted or not found."""
        if not self.is_initialized:
            return False
        try:
            firebase_auth.delete_user(firebase_uid, app=self._app)
            return True
        except firebase_auth.UserNotFoundError:
            return True
        except Exception as exc:
            logger.warning("Failed to delete Firebase user (%s).", type(exc).__name__)
            return False


_verifier: FirebaseTokenVerifier | None = None


def get_firebase_verifier() -> FirebaseTokenVerifier:
    global _verifier
    if _verifier is None:
        _verifier = FirebaseTokenVerifier(get_settings())
    return _verifier


def set_firebase_verifier(verifier: FirebaseTokenVerifier | None) -> None:
    global _verifier
    _verifier = verifier
