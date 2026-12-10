# Outflow

Outflow is a private, offline subscription tracker for Android.

- **Private**: no accounts, no analytics, no cloud sync
- **Offline**: works without an internet connection
- **Local-first**: subscription data stays on the device unless the user exports it

## Features

- Track monthly and yearly subscriptions
- Set renewal reminders with sound and vibration options
- Save optional notes on subscriptions, including promotional prices and dates
- Export and import CSV subscription backups
- Export and restore full JSON backups, including renewal history and app settings
- View renewal history and spending reports
- Switch between multiple UI languages

## Screenshots

| Home | Settings | Reports |
| --- | --- | --- |
| ![Home screen](screenshots/screenshot-1.jpg) | ![Settings screen](screenshots/screenshot-2.jpg) | ![Reports screen](screenshots/screenshot-4.jpg) |

| Currency picker | Active subscriptions |
| --- | --- |
| ![Currency picker](screenshots/screenshot-3.jpg) | ![Active subscriptions](screenshots/screenshot-5.jpg) |

## Upgrading from the original 1.0 release

Version 1.1 uses a new signing certificate because the original release key was lost.
Android cannot install it over the original 1.0 APK.

1. In the old app, export a CSV backup to a location outside the app (such as Downloads) and verify that the file exists.
2. Keep the original APK and backup somewhere safe.
3. Only after confirming the backup, uninstall 1.0 and install 1.1.
4. Import the CSV in the new app and check the subscriptions and reminder settings.

The CSV restores subscriptions, not renewal-history records or app-wide preferences.
Uninstalling removes the old private database, so do not uninstall if you need
to retain those records and have no independent backup. The new database
supports the old schema, but that does not bypass Android signing enforcement.

Future releases signed with the new key can be installed as normal updates.

## Backups in 1.1 and later

Use **Settings → Export full backup (JSON)** for device migration and disaster
recovery. It contains subscriptions (including notes), renewal history, and
app preferences. The file is plain JSON and should be stored privately; custom
ringtone files and Android system permissions are not included.

Restore replaces the current database and settings, not merges them. The app
validates the file first and saves a local recovery copy before replacing data.
Keep an external backup too: uninstalling the app deletes its local recovery copy.
CSV remains supported for subscription-only portability.

## Build

1. Clone the repository.
2. Open the project in Android Studio and let Gradle sync.
3. For debug builds, run `assembleDebug`.
4. For release builds, copy `keystore.properties.example` to `keystore.properties`, fill in your own signing values, then build the release variant.

## Requirements

- Android Studio with a recent Android SDK
- `minSdk 31` (Android 12)

No ads. No online services.
