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
- Milestone 0 (documentation and architecture): done.
- Milestone 1 (project skeleton and login): implemented on branch `m1-skeleton-login`, awaiting review.
- Milestone 2 (data layer and domain utilities): implemented on branch `m2-data-layer` (built on `m1-skeleton-login`), awaiting review.
- Milestone 3 (products): implemented on branch `m3-products` (built on `m2-data-layer`), awaiting review.
- Milestone 4 (customers and dues): implemented on branch `m4-customers` (built on `m3-products`), awaiting review.

## Documentation
1. [Requirements](docs/01-requirements.md)
2. [Architecture](docs/02-architecture.md)
3. [Database schema](docs/03-database-schema.md)
4. [Navigation and UI](docs/04-navigation-and-ui.md)
5. [Milestones](docs/05-milestones.md)
6. [Android risks](docs/06-android-risks.md)
7. [Backup and restore](docs/07-backup-restore.md)
8. [Release checklist](docs/08-release-checklist.md)

## Building
Requires JDK 17 and the Android SDK (platform 35).
```
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew lintDebug
```
Every push runs the same commands on GitHub Actions, plus an install, login and add-a-product check on Android 8.0 (API 26) and Android 15 (API 35) emulators. See `.github/workflows/android.yml`.

Release build (R8, signed with your own key, see [docs/08-release-checklist.md](docs/08-release-checklist.md)):
```
./gradlew assembleRelease
```

## Database schema
Room exports the schema to `app/schemas/`. After changing an entity, bump the database version, add a migration, build once and commit the new JSON file; CI fails if the committed schema is out of date.

## Login
Version 1 has one fixed login (ADR-12). Development default: username `dokan`, password `123456`.
Set the owner's real password before handing over the phone: put its SHA-256 in `app/src/main/java/com/chotodokan/app/domain/auth/AuthCredentials.kt` and update the password in `MainActivityFlowTest` and in `.github/scripts/emulator-smoke.sh`, `release-smoke.sh` and `accessibility-tour.sh`.

## Third-party
Noto Sans Bengali font, SIL Open Font License 1.1 (`third_party/noto-sans-bengali/OFL.txt`).
