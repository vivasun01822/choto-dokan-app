# 2. Architecture

Decisions are recorded as short ADRs. Changing one requires updating this file first.

## 2.1 Overview
```mermaid
flowchart TD
  F[Fragment + XML layout<br/>ViewBinding] -->|user events| VM[ViewModel<br/>StateFlow UI state]
  VM -->|suspend calls / Flow| R[Repository]
  VM --> D[domain: InvoiceCalculator,<br/>MoneyFormatter, parsers]
  R --> DAO[Room DAO]
  DAO --> DB[(SQLite<br/>choto_dokan.db)]
  R --> FS[ImageStore<br/>filesDir/product_images]
  R --> P[SharedPreferences<br/>session + shop settings]
```

## 2.2 Decisions

**ADR-01 Single module, single Activity.** One `app` module. `MainActivity` hosts a `NavHostFragment`. Login is a fragment destination outside the bottom-navigation tabs. Rationale: least build and navigation complexity.

**ADR-02 MVVM with StateFlow.** Each screen has one ViewModel exposing a `StateFlow<UiState>` and one-off events (messages, navigation) via a `Channel`. Fragments only render state and forward clicks.

**ADR-03 Manual dependency injection.** `ChotoDokanApp : Application` owns an `AppContainer` (database, repositories, `ImageStore`, `SettingsStore`). ViewModels are created with a small `viewModelFactory { }` helper. Rationale: Hilt adds annotation processing, build time and concepts with no benefit for ~10 screens.

**ADR-04 Business logic placement.** Pure calculations and parsing live in `domain/` as plain Kotlin with no Android imports (JVM unit-testable). Repositories own transactions and file I/O. Nothing in Fragments beyond UI.

**ADR-05 Room + Coroutines.** DAOs return `Flow` for lists and `suspend` functions for writes. Multi-table writes use `database.withTransaction { }`. `exportSchema = true`; schemas committed under `app/schemas/`.

**ADR-06 Money as Long paisa.** All amounts are `Long` paisa (`৳১২.৫০` = `1250`). Conversion happens only in `MoneyFormatter` (format) and `MoneyParser` (input). Line total = `unitPricePaisa * quantity`, no rounding needed.

**ADR-07 Bengali number formatting.** Digits are stored and computed in ASCII; displayed with Bengali digits (০-৯) and South Asian grouping (১,২৩,৪৫৬). Input fields accept both Bengali and ASCII digits.

**ADR-08 Images on disk.** `ImageStore` saves `filesDir/product_images/<uuid>.jpg`, downscaled to max 1024 px edge, JPEG quality 80, EXIF orientation applied. The DB stores only the file name. Missing or unreadable files show a placeholder. Old file is deleted when a product photo is replaced.

**ADR-09 Camera via system intent.** `ActivityResultContracts.TakePicture` into a `FileProvider` cache URI, then processed by `ImageStore`. The app does **not** declare `CAMERA` permission (declaring it would force a runtime request). Gallery pick via `GetContent` as an alternative.

**ADR-10 PDF with platform APIs.** `android.graphics.pdf.PdfDocument` (API 19+), text laid out with `StaticLayout` using a bundled **Noto Sans Bengali** font (SIL OFL) in `res/font`. A4 page; multi-page if needed. Saved to `cacheDir/invoices/` and shared with `ACTION_SEND` through `FileProvider`. Printing via `PrintManager` with the same document.

**ADR-11 Voice via RecognizerIntent.** `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` with `EXTRA_LANGUAGE = "bn-BD"` and `EXTRA_PREFER_OFFLINE = true`. Using the intent (not `SpeechRecognizer`) avoids the `RECORD_AUDIO` permission and shows the system's familiar UI. `VoiceProductParser` extracts name and price (Bengali/ASCII digits and number words such as "একশো বিশ"). If no recognizer is available, the button shows a message and typing is used.

**ADR-12 Authentication.** Username and a SHA-256 hash of the password are constants in code. Successful login sets a flag in `SharedPreferences`; logout clears it. This is a convenience lock, not strong security, and is documented as such.

**ADR-13 Settings storage.** `SharedPreferences` wrapped in `SettingsStore` (shop name, address, phone, session flag). DataStore is not used, to avoid an extra dependency.

**ADR-14 Backup format.** One `.zip` written/read through the Storage Access Framework. See [07-backup-restore.md](07-backup-restore.md). No storage permissions.

**ADR-15 No network.** The manifest declares no `INTERNET` permission.

## 2.3 Build configuration
- Gradle Kotlin DSL, version catalog (`gradle/libs.versions.toml`), JDK 17.
- `minSdk 26`, `targetSdk 35`, `compileSdk 35`, ViewBinding on, KSP for Room.
- Release: R8 minify + resource shrink; signing configured locally (not committed).

## 2.4 Dependencies (complete list for v1)
| Purpose | Library |
|---|---|
| Core | androidx.core-ktx, appcompat, activity-ktx, fragment-ktx, constraintlayout, recyclerview |
| UI | com.google.android.material |
| Navigation | androidx.navigation fragment-ktx, ui-ktx |
| Lifecycle | lifecycle viewmodel-ktx, runtime-ktx |
| Database | room-runtime, room-ktx, room-compiler (KSP) |
| Async | kotlinx-coroutines-android |
| Image EXIF | androidx.exifinterface |
| Tests | junit4, kotlinx-coroutines-test, room-testing, robolectric, androidx.test core/ext-junit |

Not used: Hilt, Compose, Retrofit, Glide/Coil, PDF libraries, DataStore, Firebase.

## 2.5 Package layout
```
com.chotodokan.app
├── ChotoDokanApp.kt, AppContainer.kt
├── data
│   ├── db        AppDatabase, migrations, converters
│   ├── entity    ProductEntity, CustomerEntity, InvoiceEntity, InvoiceItemEntity, CustomerPaymentEntity, CalculationEntity
│   ├── dao       one DAO per aggregate
│   ├── repository ProductRepository, CustomerRepository, InvoiceRepository, ReportRepository, CalculationRepository, BackupRepository
│   └── local     ImageStore, SettingsStore
├── domain        InvoiceCalculator, MoneyFormatter, MoneyParser, BanglaDigits, BanglaNumberParser, VoiceProductParser, CalculatorEngine
├── ui            auth, home, product, invoice, customer, report, calculator, backup, settings, common
└── pdf           InvoicePdfRenderer
```

## 2.6 Error handling
- Repositories return `Result`-style outcomes for writes; ViewModels map failures to Bengali messages (e.g. "সংরক্ষণ করা যায়নি, আবার চেষ্টা করুন").
- `SQLiteFullException` → "ফোনে জায়গা নেই" message.
- Images and PDFs: failures never block saving the record itself.
