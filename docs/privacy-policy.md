# TeTi Privacy Policy

TeTi is a media player for user-provided IPTV playlists (M3U / Xtream). It does
not host, provide, or distribute any channels or media content.

## Data stored on your device
- Playlist profiles you add (server URL, username, password, EPG URL) — stored
  locally on your device only, never transmitted to TeTi developers.
- Catalog data synced from your own servers (channels, movies, series, EPG).
- Preferences (buffer profile, decoder choice, optional OMDB/TMDB API keys you
  enter yourself) and watch history.
- Pro entitlement state from Google Play Billing.

## Data sent to third parties
- Requests to the IPTV servers **you** configure (your credentials are sent only
  to your server).
- Optional rating/metadata requests to OMDB/TMDB using keys you provide.
- Firebase Crashlytics: anonymous crash diagnostics only. TeTi sets custom keys
  such as `profile_type`, `parser_type` and `playback_error_code`. It never logs
  URLs, usernames, passwords, tokens, or playlist contents.
- Google Play Billing purchase verification (handled by Google Play).

## Ads & tracking
TeTi contains no advertising SDK and no third-party analytics/tracking SDKs
beyond Crashlytics crash reporting described above.

## Your control
You can delete any playlist profile in Settings at any time; deleting it removes
its locally stored catalog. Uninstalling the app removes all local data.
