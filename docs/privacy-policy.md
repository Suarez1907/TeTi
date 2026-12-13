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
  such as `profile_type`, `parser_type` and `playback_error_code`. Exception
  messages are removed before sending (only class names and stack traces are
  kept) and log lines are scrubbed of URLs and credentials, so URLs, usernames,
  passwords, tokens and playlist contents are not sent.
- Google Play Billing purchase verification (handled by Google Play).

## Backups
Android cloud backup and device transfer exclude the database (playlist
credentials, history), the Pro entitlement and app preferences. Settings ›
Backup writes a file only when you ask for it, to a location you choose; that
file contains your playlist passwords, so keep it private.

## Performance metrics
Channel start, sync and search timings are kept on the device (last 50 of
each) and shown in Settings. They are never sent anywhere.

## Ads & tracking
TeTi contains no advertising SDK and no third-party analytics/tracking SDKs
beyond Crashlytics crash reporting described above.

## Your control
You can delete any playlist profile in Settings at any time; deleting it removes
its locally stored catalog, guide data, favorites and watch history. Uninstalling the app removes all local data.
