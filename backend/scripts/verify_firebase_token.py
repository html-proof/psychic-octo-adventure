"""
Verify live Firebase Admin SDK configuration and (optionally) a real Firebase ID token.

Usage:
    # Check Admin SDK initialization only:
    python backend/scripts/verify_firebase_token.py

    # Verify a real Firebase ID token (from Android/Web Continue with Google):
    python backend/scripts/verify_firebase_token.py --token "<FIREBASE_ID_TOKEN>"
"""
import argparse
import sys
from pathlib import Path

BACKEND_DIR = Path(__file__).resolve().parents[1]
REPO_ROOT = BACKEND_DIR.parent
for path in (str(REPO_ROOT), str(BACKEND_DIR)):
    if path not in sys.path:
        sys.path.insert(0, path)

from app.core.config import get_settings  # noqa: E402
from app.core.exceptions import AppError  # noqa: E402
from app.core.firebase import FirebaseTokenVerifier  # noqa: E402


def main() -> int:
    parser = argparse.ArgumentParser(description="Verify live Firebase Admin SDK setup.")
    parser.add_argument("--token", default=None, help="Optional real Firebase ID token to verify.")
    args = parser.parse_args()

    settings = get_settings()
    verifier = FirebaseTokenVerifier(settings)
    ok = verifier.initialize()
    print(f"project_id : {settings.firebase_project_id or '(unset)'}")
    print(f"cred_path  : {settings.firebase_credentials_path or '(unset)'}")
    print(f"sdk_status : {verifier.status}")

    if not ok:
        print(
            "\nERROR: Firebase Admin SDK is not initialized.\n"
            "Download the Service Account JSON from Firebase Console -> Project settings -> "
            "Service accounts -> Generate new private key, save it to "
            "backend/secrets/firebase-service-account.json, and set FIREBASE_CREDENTIALS_PATH in backend/.env.\n"
            "NOTE: Android google-services.json cannot be used for backend Admin SDK verification."
        )
        return 1

    if not args.token:
        print("\nAdmin SDK initialized successfully. Pass --token <ID_TOKEN> to verify a real user token.")
        return 0

    try:
        identity = verifier.verify_id_token(args.token, check_revoked=True)
    except AppError as exc:
        print(f"\nTOKEN VERIFICATION FAILED ({exc.error_code}): {exc.message}")
        return 2

    print("\nTOKEN VERIFIED SUCCESSFULLY:")
    print(f"  firebase_uid     : {identity.firebase_uid}")
    print(f"  email_verified   : {identity.email_verified}")
    print(f"  sign_in_provider : {identity.provider_id}")
    print(f"  project_id       : {identity.project_id}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
