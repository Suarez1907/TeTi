# TeTi — IPTV Player for Android & Android TV

## Project Summary
TeTi (`com.teti.iptv`) is a 100% Kotlin media player for user-provided IPTV
playlists (M3U / Xtream Codes). It hosts no content of its own: it plays only
the sources the user adds, with Live TV, Movies (VOD), Series, EPG, search and
favorites — on phones, tablets and Android TV (full D-Pad support).

## Key Features
- Live TV / Movies / Series catalogs with Room + Paging 3 (10k+ channel lists)
- Media3 ExoPlayer + FFmpeg decoder, HLS/DASH/RTSP, audio/subtitle track selection
- Android TV: focus border + scale, deterministic D-Pad navigation, no focus traps
- Freemium Pro via Google Play Billing (no ads): Free = 1 playlist + basic
  playback/search; Pro = unlimited playlists, advanced EPG + auto-sync, TMDB
  enrichment, backup/restore, advanced player features
- Localizations: English (default), Türkçe, Deutsch, Español
- Firebase Crashlytics with anonymous keys only (never URLs/credentials/tokens)

## Tech Stack & Architecture
Kotlin · Jetpack Compose · Material 3 · Hilt · Room + Paging 3 · Media3
ExoPlayer + FFmpeg · WorkManager · Coil · Retrofit/OkHttp · kotlinx.serialization

Clean Architecture / MVVM is preserved:
`ui/` (screens, viewmodels, device focus layer) → `repository/` →
`data/` (local Room, remote parsers) · `player/` · `billing/` · `core/crash/`

## Build & Setup
```bash
./gradlew testDebugUnitTest assembleRelease
```
- Version is single-sourced in `gradle.properties` (`VERSION_NAME=1.2.0`,
  `VERSION_CODE=120`). CI overrides from the `v<version>` git tag.
- `app/google-services.json` in the repo is a **placeholder** so local builds
  work. Inject the real file from CI secrets before release; Crashlytics is a
  no-op when Firebase is not initialised.
- Play Console product ids are placeholders in `EntitlementRepository`
  (`teti_pro_yearly`, `teti_pro_lifetime`) — create them in Play Console and
  replace before publishing.
- Release signing: configure a keystore via CI secrets (see workflow).

## Screenshots
<!-- TODO: add phone + TV screenshots here -->
| Phone | Android TV |
|---|---|
| _placeholder_ | _placeholder_ |

## License & Legal Disclaimer
TeTi is a media player only. It does not host, provide, or distribute any TV
channels, broadcasts, or media content. Users are solely responsible for the
playlists they add and for having the legal right to access their content.
See the in-app disclaimer (first launch & Settings) and the
[Privacy Policy](docs/privacy-policy.md).
