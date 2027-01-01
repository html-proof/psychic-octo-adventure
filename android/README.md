# Sonora — Native Android Music Streaming App (Java)

Native Android (100% Java + XML + Material 3) music streaming application connected to the public catalog endpoints of the **FastAPI + GaanaPy** backend in `../backend`.

No login, signup, or Google/Firebase Authentication is required. The app launches directly into Home and persists favorites, playlists, saved albums/artists/playlists, preferences, search history, listening history, and continue-listening progress locally on the device (`LocalUserDataStore`).

## Architecture

- **Language:** Java 17 (zero Kotlin source files)
- **UI:** XML Layouts, ViewBinding, Material 3 Components, RecyclerView (`ListAdapter`/`DiffUtil`), Glide
- **Networking:** Retrofit 2, OkHttp 4 (timeouts, debug logging, `X-Region: IN` headers, request cancellation)
- **Playback:** AndroidX Media3 (`ExoPlayer`, `HLS`, `OkHttpDataSource`, `MediaSessionService`, `DefaultMediaNotificationProvider`)
- **Local storage:** On-device JSON persistence via `LocalUserDataStore` (no account/login needed)
- **Catalog API:** Uses `/api/v1/music/*` and `/api/v1/onboarding/*` (`languages`, `genres`, `artists`)

## Quick Start

1. **Backend connection:**
   - Default API URL is configured to `https://psychic-octo-adventure-0dri.onrender.com/api/v1/` in [gradle.properties](gradle.properties).
   - You can override the API base URL at build time via `-PAPI_BASE_URL=http://10.0.2.2:8001/api/v1/` or in **Profile → Settings → Change API base URL (Debug)**.
2. **Build & test:**
   ```powershell
   cd android
   .\gradlew.bat clean testDebugUnitTest assembleDebug assembleRelease
   ```
   - Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`
   - Release APK: `android/app/build/outputs/apk/release/app-release.apk` (uses `android/keystore.properties` if present, otherwise falls back to debug signing for local testing)
3. **Run instrumentation tests on emulator/device:**
   ```powershell
   .\gradlew.bat connectedDebugAndroidTest
   ```

## Security Notes

- Release builds enforce **HTTPS-only** via `src/main/res/xml/network_security_config.xml`.
- Debug builds permit cleartext HTTP **only** for `10.0.2.2`, `127.0.0.1`, and `localhost` (`src/debug/res/xml/network_security_config.xml`).
- `allowBackup="false"` keeps local data on the device.
- No Firebase/Google Auth SDKs, login screens, or service-account credentials are included in Android.

## Known Backend / Upstream Gaps

- **Lyrics:** No `/api/v1/music/lyrics` endpoint exists in the current backend. `LyricsRepository` honestly reports unavailable rather than inventing lyrics or timestamps.
- **Video mode:** `NormalizedSong` currently only returns audio stream URLs (`stream_urls`). The Audio/Video toggle in `PlayerActivity` stays hidden unless a track includes `metadata.video_url`.
- **Personalized backend recommendations:** Disabled on Android without user accounts; Home displays regional trending, new releases, continue listening, recently played, and frequently played sections.
- **Live GaanaPy audio stream URLs:** Upstream `songDetail` can intermittently return empty/403 fallback metadata (`stream_detail_available: false`), so `stream_urls` fields may be `null`. The app surfaces an honest `"Stream URL is currently unavailable"` error rather than faking playback.
