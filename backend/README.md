# Music Application Backend (FastAPI + Firebase Auth + PostgreSQL + GaanaPy)

A production-oriented modular monolith backend built around the existing **GaanaPy** music-provider library (`api/gaanapy.py`).

## Architecture Overview

```
Frontend (Continue with Google)
  └─ Firebase Authentication SDK ──▶ Firebase ID Token
                                          │
                                          ▼
FastAPI Backend (/api/v1) ◀─── Authorization: Bearer <ID_TOKEN>
  ├─ Firebase Admin SDK verifies signature, exp, iss, aud, project & revocation
  ├─ PostgreSQL 16/18 (SQLAlchemy 2.0 + asyncpg + Alembic)
  │    └─ firebase_uid (unique) ──▶ users.id (UUID PK) ──▶ preferences, search, playback, library, recommendations
  ├─ Optional Redis cache (graceful in-memory TTL fallback)
  └─ GaanaPy anti-corruption layer (api/gaanapy.py)
```

- **Single Identity System:** Firebase Authentication handles Google Sign-In exclusively. No passwords are stored and no second OAuth/JWT login system is issued.
- **Fail-Closed Auth:** If Firebase credentials are not configured on the server, protected endpoints return `503 Service Unavailable` (`firebase_not_configured`) instead of bypassing verification.
- **License & Terms Notice:** The upstream `GaanaPy` repository is licensed under **GPL-3.0** (`../LICENSE`) and is an unofficial client for Gaana. Review GPL-3.0 obligations and Gaana's terms of service before any commercial distribution.

## Database Tables (`0001_initial_schema`)

All primary keys are PostgreSQL `UUID`s and all timestamps are UTC `TIMESTAMPTZ`.

| Table | Purpose | Key Constraints |
|---|---|---|
| `users` | Application users (`id` UUID PK, `firebase_uid` unique) | `uq_users_firebase_uid` |
| `user_preferences` | Preferred languages, artists, genres (JSONB) | `uq_user_preferences_user_id` |
| `songs` | Canonical shared song catalog metadata | `uq_songs_provider_song_id`, `duration >= 0` |
| `search_history` | Authenticated user searches | FK `users.id` CASCADE, `results_count >= 0` |
| `listening_history` | One logical row per `playback_session_id` | `uq_listening_history_playback_session_id`, completion `0..100`, valid state CHECK |
| `playback_events` | Append-only event log for auditing & reconstruction | `uq_playback_events_user_idempotency`, valid `event_type` CHECK |
| `user_library` | Saved / favorite songs | `uq_user_library_user_song` |
| `saved_albums` | Saved provider albums | `uq_saved_albums_user_provider_id` |
| `saved_artists` | Saved / followed provider artists | `uq_saved_artists_user_provider_id` |
| `saved_playlists` | Saved provider playlists | `uq_saved_playlists_user_provider_id` |
| `user_playlists` | Custom user-created playlists | FK `users.id` CASCADE |
| `user_playlist_songs` | Ordered songs inside custom playlists | `uq_user_playlist_songs_playlist_song` |
| `recommendation_interactions` | Logged recommendation feedback for future ML | valid `interaction_type` CHECK |

## Account Deletion Retention Policy

`DELETE /api/v1/auth/account` and `DELETE /api/v1/users/me` permanently delete:
- The user record (`users`) and cascades to `user_preferences`, `search_history`, `listening_history`, `playback_events`, `user_library`, `saved_albums`, `saved_artists`, `saved_playlists`, `user_playlists`, `user_playlist_songs`, and `recommendation_interactions`.
- The Firebase Authentication user via Firebase Admin SDK (`delete_user`).
- Shared non-personal catalog rows in `songs` are retained.

## Local Setup (Windows PowerShell)

```powershell
# 1. Create virtualenv and install dependencies (Python 3.12+)
py -3.12 -m venv .venv
.\.venv\Scripts\pip install -r backend\requirements.txt

# 2. Configure environment
Copy-Item backend\.env.example backend\.env
# Edit backend\.env with DATABASE_URL, FIREBASE_PROJECT_ID, FIREBASE_CREDENTIALS_PATH

# 3. Apply Alembic migrations
cd backend
..\.venv\Scripts\alembic upgrade head

# 4. Run the API server (with repo root on PYTHONPATH so GaanaPy is importable)
$env:PYTHONPATH = "$((Get-Location).Parent.Path);$((Get-Location).Path)"
..\.venv\Scripts\uvicorn app.main:app --host 127.0.0.1 --port 8001 --reload
```

Interactive OpenAPI docs: `http://127.0.0.1:8001/docs`

## Docker Compose

```powershell
cd backend
docker compose up --build -d
docker compose ps
```

Services: `postgres` (`postgres:16-alpine`), `redis` (`redis:7-alpine`), `backend` (port `8001`).
`backend/entrypoint.sh` automatically runs `alembic upgrade head` before starting Uvicorn.

## Running Automated Tests

```powershell
# Original GaanaPy unit tests (55 tests)
.\.venv\Scripts\python.exe -m pytest tests\ -v

# Backend integration tests against real PostgreSQL
$env:TEST_DATABASE_URL = "postgresql+asyncpg://postgres@127.0.0.1:55432/music_app_test"
.\.venv\Scripts\python.exe -m pytest backend\tests\ -v
```

> **Important:** Automated backend tests use an isolated `MockFirebaseTokenVerifier` and `FakeGaanaPyClient` for repeatability. Passing mocked tests does **not** verify a live Firebase project or Google Sign-In flow.

## Real Firebase Google Sign-In Verification Steps

1. Create a project in the [Firebase Console](https://console.firebase.google.com/).
2. Enable **Authentication → Sign-in method → Google**.
3. Register a Web app and configure authorized domains (e.g., `localhost`).
4. In **Project settings → Service accounts**, generate a private key JSON file and save it outside Git (e.g. `backend/secrets/firebase-service-account.json` — ignored by `.gitignore`).
5. Set in `backend/.env`:
   ```env
   FIREBASE_PROJECT_ID=your-real-project-id
   FIREBASE_CREDENTIALS_PATH=./secrets/firebase-service-account.json
   ```
6. Obtain a real Firebase ID token from your frontend after `signInWithPopup(auth, new GoogleAuthProvider())` (`await user.getIdToken()`).
7. Verify against the running backend:
   ```powershell
   curl -X POST http://127.0.0.1:8001/api/v1/auth/firebase `
     -H "Content-Type: application/json" `
     -d '{"id_token":"<REAL_FIREBASE_ID_TOKEN>"}'
   ```
   Confirm `200 OK`, `authenticated: true`, a newly generated PostgreSQL UUID in `user.id`, and `/ready` reporting `"firebase_auth": "configured"`.

## Recommendation Engine Note

`GET /api/v1/recommendations` uses a deterministic, transparent, multi-signal **rule-based scoring engine** (`rule_based_v1`) behind the `RecommendationStrategy` protocol. It is **not** an AI/ML model; the protocol allows plugging in an ML ranker later without changing API contracts or stored interaction logs.
