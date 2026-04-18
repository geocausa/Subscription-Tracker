# Outflow

Outflow is a private, offline subscription tracker for Android.

- **Private**: no accounts, no analytics, no cloud sync
- **Offline**: works without an internet connection
- **Local-first**: subscription data stays on the device unless the user exports it

## Features

- Track monthly and yearly subscriptions
- Set renewal reminders with sound and vibration options
- Export and import CSV backups
- View renewal history and spending reports
- Switch between multiple UI languages

## Build

1. Clone the repository.
2. Open the project in Android Studio and let Gradle sync.
3. For debug builds, run `assembleDebug`.
4. For release builds, copy `keystore.properties.example` to `keystore.properties`, fill in your own signing values, then build the release variant.

## Requirements

- Android Studio with a recent Android SDK
- `minSdk 31` (Android 12)

No ads. No online services.
