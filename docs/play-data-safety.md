# Google Play Data safety answers

Based on the code in this repository (v1.3.0). Re-check after adding any SDK.

| Question | Answer | Why |
|---|---|---|
| Does the app collect or share user data? | Yes (crash logs only) | Firebase Crashlytics |
| Data types collected | App info and performance › Crash logs, Diagnostics | Crashlytics stack traces and anonymous keys |
| Is it shared with third parties? | No | Crashlytics is a service provider to the developer |
| Is it processed ephemerally? | No | Crashlytics stores reports |
| Is collection required? | Yes | No in-app opt-out yet |
| Purpose | App functionality, Analytics (crash diagnostics) | |
| Is data encrypted in transit? | Yes | Crashlytics uses HTTPS |
| Can users request deletion? | Yes | Uninstall removes local data; Crashlytics data per Firebase retention |
| Personal info (name, email, account ids) | Not collected | Playlist logins stay on the device |
| Financial info | Not collected by the app | Google Play handles payments |
| Location, contacts, photos, files | Not collected | The local M3U file is read on the device only |

Not "collected" in Play's sense: playlist credentials, catalogs, favorites,
watch history and performance metrics never leave the device. Requests to the
user's own IPTV server, TMDB and OMDb are made on the user's behalf.

## Permissions to declare
- `INTERNET`, `ACCESS_NETWORK_STATE`: streaming and sync.
- `POST_NOTIFICATIONS`: EPG programme reminders (asked when the user first sets one).

## Content rating / policy notes
- The app ships no channels or content. First launch shows a disclaimer.
- Store listing and screenshots must not show copyrighted channels or logos.
