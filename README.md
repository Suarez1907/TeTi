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
- Player: hot (reused) ExoPlayer, channel up/down and an in-player channel
  drawer, auto reconnect with backoff, live-edge recovery, decoder fallback,
  per-profile and per-channel User-Agent/Referer (`#EXTVLCOPT`), PiP, gestures
- Delta sync: Xtream lists download in parallel and are written in one
  transaction; favorites/hidden flags survive, removed items are dropped, a
  failed download leaves the previous catalog intact
- Search: FTS4 over a Turkish-normalised key (İ/ı, accents), then substring,
  then typo-tolerant fallback
- EPG per profile, only for known channels, a short window, tvg-shift support
- Parental lock (PIN-hidden categories), hidden channels, resume last channel,
  lite mode for weak TV boxes, on-device performance metrics
- Freemium Pro via Google Play Billing (no ads): Free = 1 playlist, Live TV,
  Movies, Series, now/next, search, favorites, parental lock. Pro = unlimited
  playlists, background auto-sync, 7-day grid guide with reminders, catch-up
  and PiP, TMDB details, backup/restore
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
./gradlew testDebugUnitTest assembleRelease bundleRelease
```
- Version is single-sourced in `gradle.properties` (`VERSION_NAME=1.3.0`,
  `VERSION_CODE=130`). CI checks that a `v<version>` tag matches it.
- `app/google-services.json` in the repo is a **placeholder** so local builds
  work. Inject the real file from CI secrets before release; Crashlytics is a
  no-op when Firebase is not initialised.
- Play Console product ids are placeholders in `EntitlementRepository`
  (`teti_pro_yearly`, `teti_pro_lifetime`) — create them in Play Console and
  replace before publishing.
- Release signing: run `scripts/create-release-keystore.sh` once and add
  `TETI_KEYSTORE_BASE64`, `TETI_KEYSTORE_PASSWORD`, `TETI_KEY_ALIAS` and
  `TETI_KEY_PASSWORD` as repository secrets. Without them CI signs with a debug
  key: installable, but not accepted by Play and not upgradeable across builds.
- Stream URLs are stored without credentials (`xt:live/123.ts`) and resolved at
  play time; navigation carries only content ids.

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
