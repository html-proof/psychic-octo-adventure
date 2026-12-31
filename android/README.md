# Sonora — Native Android Music Streaming App (Java)

Native Android (100% Java + XML + Material 3) music streaming application connected directly to the existing **FastAPI + Firebase Authentication + PostgreSQL + GaanaPy** backend in `../backend`.

## Architecture

- **Language:** Java 17 (zero Kotlin source files)
- **UI:** XML Layouts, ViewBinding, Material 3 Components, RecyclerView (`ListAdapter`/`DiffUtil`), ViewPager2, Glide
- **Networking:** Retrofit 2, OkHttp 4 (timeouts, redacted debug logging, single-flight Firebase ID token refresh authenticator, request cancellation)
- **Playback:** AndroidX Media3 (`ExoPlayer`, `HLS`, `OkHttpDataSource`, `MediaSessionService`, `DefaultMediaNotificationProvider`)
- **Authentication:** Firebase Authentication (Google Sign-In only) + Android Keystore `AES/GCM/NoPadding` encrypted session storage (`SecureTokenStore`)
- **Backend contract:** Matches every router under `/api/v1/` (`auth`, `users`, `onboarding`, `music`, `playback`, `history`, `library`, `recommendations`)

## Quick Start

1. **Ensure the backend is running** on port `8001` (from repo root):
   - Health check: `http://127.0.0.1:8001/health`
   - Android emulator loopback URL (debug default): `http://10.0.2.2:8001/api/v1/`
   - You can override the API base URL at build time via `-PAPI_BASE_URL=https://your-host/api/v1/` or in **Profile → Settings → Change API base URL (Debug)**.
2. **Configure Firebase Google Sign-In:**
   - Download `google-services.json` from Firebase Console (Android app package `com.sonora.music`, with your debug/release SHA-1 registered and **Authentication → Sign-in method → Google** enabled).
   - Place it at `android/app/google-services.json` (gitignored).
   - Gradle automatically applies `com.google.gms.google-services` when the file exists.
   - For the FastAPI backend: locally set `FIREBASE_CREDENTIALS_PATH=./secrets/serviceAccountKey.json` in `backend/.env`; on **Render**, set `FIREBASE_CREDENTIALS_JSON` (paste raw JSON or base64 of your service-account key) or upload a Secret File named `serviceAccountKey.json` under `/etc/secrets/` so `/ready` reports `"firebase_auth": "configured"`.
3. **Build & test:**
   ```powershell
   cd android
   .\gradlew.bat assembleDebug testDebugUnitTest lintDebug
   ```
   Debug APK output: `android/app/build/outputs/apk/debug/app-debug.apk`
4. **Run instrumentation tests on emulator/device:**
   ```powershell
   .\gradlew.bat connectedDebugAndroidTest
   ```

## Security Notes

- Release builds enforce **HTTPS-only** via `src/main/res/xml/network_security_config.xml`.
- Debug builds permit cleartext HTTP **only** for `10.0.2.2`, `127.0.0.1`, and `localhost` (`src/debug/res/xml/network_security_config.xml`).
- `allowBackup="false"` and Keystore-backed encryption protect cached tokens.
- No service-account credentials or hardcoded user IDs exist in Android.

## Known Backend / Upstream Gaps

- **Lyrics:** No `/api/v1/music/lyrics` endpoint exists in the current backend. `LyricsRepository` honestly reports unavailable rather than inventing lyrics or timestamps.
- **Video mode:** `NormalizedSong` currently only returns audio stream URLs (`stream_urls`). The Audio/Video toggle in `PlayerActivity` stays hidden unless a track includes `metadata.video_url`.
- **Playlist edit/reorder & playlist search:** `backend/app/api/v1/library.py` does not yet expose `PATCH/PUT /library/playlists/{id}` or track reorder endpoints; `music/search` supports `all`, `songs`, `albums`, and `artists`.
- **Live GaanaPy audio stream URLs:** Upstream `songDetail` currently returns empty/403 fallback metadata (`stream_detail_available: false`), so `stream_urls` fields come back `null`. The app surfaces an honest `"Stream URL is currently unavailable"` error rather than faking playback.
