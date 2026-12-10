# Outflow

**Your subscriptions. Your data. Your device.**

Outflow is a free, private, offline subscription tracker for Android. Track recurring expenses, keep renewal reminders and understand your spending without accounts, analytics, ads or cloud sync.

[**Download Outflow v1.1.1 (APK)**](https://github.com/geocausa/Subscription-Tracker/releases/download/v1.1.1/Outflow-v1.1.1.apk) · [Latest release and changelog](https://github.com/geocausa/Subscription-Tracker/releases/latest) · [SHA-256 checksum](https://github.com/geocausa/Subscription-Tracker/releases/download/v1.1.1/SHA256SUMS.txt)

**Android 12 or later** · **No internet permission** · **Local-first**

## Features

- Track monthly and yearly subscriptions, trial periods, renewal dates and optional notes.
- See monthly and annual spending estimates with separate totals for each currency; no automatic currency conversion.
- View payment history, spending trends, category breakdowns and lifetime spending.
- Configure renewal and trial reminders with sound and vibration options. Delivery depends on Android notification permissions and battery policies.
- Export and import subscriptions with CSV, or use a full JSON backup to retain notes, renewal history and app preferences.
- Restore a previous local recovery copy when needed; export a rescue archive for manual recovery.
- Choose from three themes and six interface languages: English, Spanish, French, German, Italian and Romanian.
- Use adaptive layouts on narrow and wide windows, including rotation, larger text and foldable/flip-style emulator configurations.

## Screenshots

Actual screenshots from the signed **v1.1.1** APK. All subscriptions and payments shown are fictional demonstration data.

| Dashboard | Subscription details | Edit subscription |
| :---: | :---: | :---: |
| <img src="screenshots/v1.1.1-home.png" alt="Outflow dashboard with separate pound and euro spending totals" width="250"> | <img src="screenshots/v1.1.1-details.png" alt="Subscription details with current price, next renewal, lifetime spend and notes" width="250"> | <img src="screenshots/v1.1.1-editor.png" alt="Subscription editor with billing, category and reminder controls" width="250"> |

| Spending reports | Backup and recovery |
| :---: | :---: |
| <img src="screenshots/v1.1.1-reports.png" alt="Spending reports with monthly trends and category breakdown" width="250"> | <img src="screenshots/v1.1.1-backups.png" alt="Settings with JSON and CSV backup, recovery copies and rescue archive" width="250"> |

### Wide-window layout

<img src="screenshots/v1.1.1-wide.png" alt="Outflow dashboard in an expanded Android emulator viewport" width="520">

The wide-window screenshot is from a resized Android emulator viewport, not a photograph of a particular foldable phone. Generic book-style and horizontal-fold emulators and Android 17 split-screen have also been tested. Manufacturer-specific behaviour on physical devices is not certified.

## Install or update

Download the signed APK from the [latest GitHub release](https://github.com/geocausa/Subscription-Tracker/releases/latest). Android may ask you to allow installation from your browser or file manager. Install only from the trusted repository.

**Already using v1.1?** Export a full JSON backup first, then install v1.1.1 directly over v1.1. Do not uninstall. The signing certificate is unchanged, and an in-place upgrade has been tested with subscriptions, notes, payment history and settings retained.

### Upgrading from the original 1.0 release

Starting with v1.1, Outflow uses a replacement signing certificate because the original release key was lost. Android cannot install the new signed APK over the original 1.0 APK.

1. In the old app, export a CSV backup to a location outside the app, such as Downloads, and verify that the file exists and contains your subscriptions.
2. Keep the original APK and backup somewhere safe.
3. Only after confirming the backup and understanding the limitations below, uninstall 1.0 and install the latest release.
4. Import the CSV in the new app and check your subscriptions and reminder settings.

CSV restores subscriptions, not renewal-history records or app-wide preferences. Uninstalling removes the private database: **do not uninstall if you need to retain those records and have no independent backup**. Database schema compatibility does not bypass Android signing enforcement.

## Backups and privacy

For device migration and disaster recovery, use **Settings → Export full backup (JSON)**. This includes subscriptions, notes, renewal history and app preferences. The file is plain JSON and should be stored privately. Custom ringtone files and Android system permissions are not included.

Restore replaces the current data and settings rather than merging them. Outflow validates the file and saves a local recovery copy before replacing data. Keep an independent external backup, since uninstalling removes the local recovery copies. CSV remains available for subscription-only portability.

Outflow does not require accounts, analytics, ads or internet access. User-initiated exports can be shared with other apps or stored with an external provider of your choice.

## Compatibility and quality

v1.1.1 was verified on Android 12 through Android 17 emulators:

- 29 unit tests and 105 integration/recovery checks across API 31–37.
- Exact signed v1.1 upgrade, rotation, large text, generic fold/flip configurations and interactive split-screen.
- Synthetic backup round-trip with 1,000 subscriptions and 10,000 payments; every subscription and payment record matched.
- Basic TalkBack focus checks, APK permission and signature inspection, dependency advisory scan.

These tests are not exhaustive physical-device or accessibility certification. See [quality evidence and limitations](docs/QUALITY.md) for the detailed verification record.

## Build from source

Requirements: JDK 21, Android Studio or the Android command-line SDK, Android SDK platform 34 and build-tools 36.0.0. Minimum supported runtime: API 31 (Android 12).

1. Clone the repository and open it in Android Studio, or use the checked-in Gradle wrapper.
2. Build a debug APK with `./gradlew :app:assembleDebug`.
3. Run unit tests with `./gradlew :app:testDebugUnitTest`.
4. For a release build, copy `keystore.properties.example` to `keystore.properties`, configure your own private signing key, then run `./gradlew :app:assembleRelease`.

A self-signed build cannot update an official signed installation unless it uses the same signing certificate. Never commit signing credentials.

[Release notes](https://github.com/geocausa/Subscription-Tracker/releases) · [Report an issue](https://github.com/geocausa/Subscription-Tracker/issues) · [Quality documentation](docs/QUALITY.md)
