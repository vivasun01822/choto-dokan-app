# ছোট দোকান (Choto Dokan)

A lightweight, offline-first Android app for managing a small plastic-goods shop.
Built for a single, older user: Bengali UI, large text, large buttons, few steps.

| | |
|---|---|
| Platform | Android native, minSdk 26 (Android 8.0) |
| Language | Kotlin, XML Views |
| Architecture | MVVM, single-module, manual DI |
| Storage | Room (SQLite), local files for images |
| Network | None. No backend, no cloud |

## Status
Milestone 0 (documentation and architecture) is complete. No application code yet.

## Documentation
1. [Requirements](docs/01-requirements.md)
2. [Architecture](docs/02-architecture.md)
3. [Database schema](docs/03-database-schema.md)
4. [Navigation and UI](docs/04-navigation-and-ui.md)
5. [Milestones](docs/05-milestones.md)
6. [Android risks](docs/06-android-risks.md)
7. [Backup and restore](docs/07-backup-restore.md)

## Building
Starts in Milestone 1. Requires JDK 17 and the Android SDK (platform 35, build-tools 35).
```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```
