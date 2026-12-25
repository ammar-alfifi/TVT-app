# Privacy policy — Watch Tracker

Last updated: 2026-12-24

## In short
Watch Tracker has no analytics, no ads and no automatic crash reporting. Most of your data stays on your device. If you connect an optional Google Drive account, your backup is encrypted on your device before upload and stored in your own Google Drive; the developer neither collects nor receives the backup and cannot decrypt it. Your passphrase is never sent or stored, and the backup cannot be read without it.

## Stored on the device
- Your lists, folders, list items and smart lists.
- Your ratings, reviews, likes, watch history and episode progress.
- Your library, watchlist and profile details (local display name and profile image).
- Notification settings and follows.
- Display preferences: theme, app language, title and description language, poster language, rating scale, spoiler protection and hidden recommendations.
- Temporary data for faster use: cached poster images, search history and response caches.
- A file you export yourself with "Export backup" stays where you choose and is not encrypted by the app; keep it somewhere safe.

None of it leaves the device except as described below.

## Local backup (optional)
- "Export backup" saves a full copy of your data to a file the user chooses.
- "Import backup" reads a backup file and adds what it contains without deleting anything on the device.

## Google Drive account and backup (optional)
When you connect a Google Drive account:
- The app talks directly to Google OAuth and Google Drive over HTTPS using the minimum `drive.file` scope (app-created files only) plus `openid` and `email` for account identity. No developer server sits in the path, and no client secret is embedded in the app. Google may phrase this as “see, edit, create, and delete only the specific Google Drive files you use with this app”; it does not cover the rest of your Google Drive, only the `TVT Backups` and `TVT Shares` folders this app creates.
- Your backup (lists, ratings, reviews, watch history, episode progress, notification settings, local display name, profile image and some preferences) is encrypted on your device before upload with a key derived from your chosen passphrase (PBKDF2-HMAC-SHA256) and AES-256-GCM.
- The encrypted backup is stored in a private app folder named `TVT Backups` in your Google Drive, keeping the latest 3 copies. Google sees metadata (account, times, sizes, IP address) as with any Google service; it does not see your library content because it is encrypted before upload. Your profile picture is also stored inside the backup as image data (whether picked from your device or supplied as a link), so restoring it does not depend on the original link staying online.
- Your passphrase is **never** sent to Google or stored; it is used on your device to derive the key, and opening the encrypted backup is what proves it. Losing the passphrase means the backup cannot be opened; there is no reset.
- Creating a public share link (profile or list) creates a separate encrypted file in `TVT Shares` with anyone-with-the-link reader access and discovery disabled; its key is derived from the token in the link. You can revoke or rotate the link from the app. Expiry is checked in the app when opening; Google does not delete the file automatically after the expiry date.

## What we do not do
- No usage analytics, no ads, no trackers, no automatic crash reporting.
- No permission beyond what a visible feature needs.
- We never sell or share data for commercial purposes.
- The developer does not collect, receive or hold keys to your backups.

## Other network requests
To discover titles, open details and fetch ratings, the app sends title ids or search terms to public data services (such as TMDB, TVmaze and IMDb rating services) through the project proxy or directly to Cinemeta and TMDB/IMDb image hosts. These requests do not include your library or ratings. Account, backup and public share-link traffic never goes through that proxy.

## Deleting data
- **Local:** there is no full wipe button inside the app; clear all local data from "System settings → Apps → App storage → Clear data" or uninstall the app.
- **Sign out:** clears the local account session and the temporary network request cache; it does not delete the Google Drive backup.
- **Google Drive backups:** from the account or settings screen you can use "Delete my Google Drive backups" to delete only the backup/share folders and files the app created and attempt to revoke the grant; data on this device stays. You can also revoke or rotate links from the app, or delete the files directly in Google Drive.

## Children
The app is not directed at children under 13.

## Changes
Any change to this policy ships with a new app version, and the date above is updated.

## Contact
For any privacy question, open an issue in the project repository or use the developer contact address on the Play listing.
