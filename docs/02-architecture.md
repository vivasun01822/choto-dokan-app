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

**ADR-03 Manual dependency injection.** `ChotoDokanApp : Application` owns an `AppContainer` (database, repositories, `ImageStore`, `SettingsStore`). ViewModels are created with a small `viewModelFactory { }` helper, or `savedStateViewModelFactory { handle -> }` when a screen keeps state across process death (product screens, M3). Rationale: Hilt adds annotation processing, build time and concepts with no benefit for ~10 screens.

**ADR-04 Business logic placement.** Pure calculations and parsing live in `domain/` as plain Kotlin with no Android imports (JVM unit-testable). Repositories own transactions and file I/O. Nothing in Fragments beyond UI.

**ADR-05 Room + Coroutines.** DAOs return `Flow` for lists and `suspend` functions for writes. Multi-table writes use `database.withTransaction { }`. `exportSchema = true`; schemas committed under `app/schemas/` (KSP argument `room.schemaLocation`). DAOs are interfaces, entities are used directly as data models (no separate domain models), and `InvoiceStatus` is stored as text through Room's built-in enum support. Room 2.6.1 with KSP 2.0.21-1.0.28.

**ADR-06 Money as Long paisa.** All amounts are `Long` paisa (`৳১২.৫০` = `1250`). Conversion happens only in `MoneyFormatter` (format) and `MoneyParser` (input). Line total = `unitPricePaisa * quantity`, no rounding needed.

**ADR-07 Bengali number formatting.** Digits are stored and computed in ASCII; displayed with Bengali digits (০-৯) and South Asian grouping (১,২৩,৪৫৬). Input fields accept both Bengali and ASCII digits.

**ADR-08 Images on disk.** `ImageStore` saves `filesDir/product_images/<uuid>.jpg`, downscaled to max 1024 px edge, JPEG quality 80, EXIF orientation applied. The DB stores only the file name. Missing or unreadable files show a placeholder. Old file is deleted when a product photo is replaced. Since M3: a new photo is saved as soon as it is taken or picked (so it can be previewed); `ProductRepository.update` deletes the replaced or removed file only after the row is saved, and the form deletes photos that were never saved (replaced again, removed, or form closed). Files are written to a temporary name and renamed when complete. A cached preview is used only while its file exists.

**ADR-09 Camera via system intent.** `ActivityResultContracts.TakePicture` into a `FileProvider` cache URI (`cacheDir/camera/`, authority `${applicationId}.fileprovider`), then processed by `ImageStore`. The capture URI is kept in `SavedStateHandle`, and the file is read even when the camera app reports "cancelled" (risk R5). The app does **not** declare `CAMERA` permission (declaring it would force a runtime request). Gallery pick via `GetContent` as an alternative.

**ADR-10 PDF with platform APIs.** `android.graphics.pdf.PdfDocument` (API 19+), text laid out with `StaticLayout` using a bundled **Noto Sans Bengali** font (SIL OFL) in `res/font`. A4 page; multi-page if needed. Saved to `cacheDir/invoices/` and shared with `ACTION_SEND` through `FileProvider`. Printing via `PrintManager` with the same document. **M6:** the header shows the shop name, address and phone from `SettingsStore.shopInfo()` (the settings screen comes in M11; until then the name is "ছোট দোকান" and no address or phone is printed). Rows are never split across pages; the column titles repeat on every page; totals follow the last row or start a new page (`InvoicePagination`). A cancelled invoice gets a large red "বাতিল" across each page, the cancel date, reason and amount to hand back, and no due lines. Files are written to a temporary name and renamed; PDFs older than a day are removed on the next export. The Noto Sans Bengali files have no Latin letters, so Latin text and the colon fall back to the system font, which the PDF embeds as well.

**ADR-11 Voice via RecognizerIntent.** `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` with `EXTRA_LANGUAGE = "bn-BD"` (since 2026-12-19 without `EXTRA_PREFER_OFFLINE`: on the owner's phone, without the Bengali offline pack, Google answered "Voice search isn't available" instead of using the internet; Google now uses the internet, or the offline pack when there is no connection). Using the intent (not `SpeechRecognizer`) avoids the `RECORD_AUDIO` permission and shows the system's familiar UI. `VoiceProductParser` extracts name and price (Bengali/ASCII digits and number words such as "একশো বিশ"). If no recognizer is available, the button shows a message and typing is used. **M7:** `ui/product/VoiceInput` builds the intent (also `EXTRA_LANGUAGE_PREFERENCE = "bn-BD"`, free-form model, up to 5 results, a Bengali prompt), checks `resolveActivity` before launching (and still catches `ActivityNotFoundException`), and maps the result codes to `VoiceResult` (heard, cancelled, not understood, needs internet, failed) through an `ActivityResultContract`. The manifest's `<queries>` names `android.speech.action.RECOGNIZE_SPEECH` so Android 11+ lets the app see the recogniser. `domain/voice/BanglaNumberParser` reads Bengali and ASCII digits and number words up to lakhs (০ to ৯৯ with spoken variants, শো/শ/শত, হাজার, লাখ/লক্ষ, glued forms like "দুশো" and "বারোশো", দেড়, আড়াই, সাড়ে, সোয়া, পৌনে) into hundredths; `VoiceProductParser` takes the recogniser's alternatives, finds the price next to টাকা / পয়সা / ৳ (or a number at the end), tells বিক্রি দাম from কেনা দাম by the cue words around each amount (কেনা, ক্রয়, খরচ, বিক্রি, বেচা; before or after it, also "নব্বই টাকায় কেনা"), finds a unit said with a price, after প্রতি or after একক, strips filler words (দাম, মাত্র, …) and returns the name, both prices in paisa and the unit. `ProductFormViewModel.onVoiceResult` puts them into the form (A13), selects the unit, lists what was filled (`VoiceField`) and keeps what was heard in `SavedStateHandle`; it never saves.

**ADR-12 Authentication.** Username and a SHA-256 hash of the password are constants in `domain/auth/AuthCredentials.kt`; `AuthValidator` checks them. The username is trimmed and compared without case (phone keyboards capitalise and add spaces); the password is compared exactly. Successful login sets a flag in `SharedPreferences` (written with `commit()` on the IO dispatcher so it survives an immediate kill); logout clears it. This is a convenience lock, not strong security, and is documented as such.

**ADR-13 Settings storage.** `SharedPreferences` wrapped in `SettingsStore` (shop name, address, phone, session flag). DataStore is not used, to avoid an extra dependency.

**ADR-14 Backup format.** One `.zip` written/read through the Storage Access Framework. See [07-backup-restore.md](07-backup-restore.md). No storage permissions. **M10:** `data/repository/BackupRepository` does the work behind a `BackupOperations` interface (a fake in screen tests). The database is copied while Room's write lock is held (`runInTransaction`), so the copy is consistent even with the WAL, then the copy is opened on its own with `SQLiteDatabase`, its WAL folded in and checked. The zip is written with `java.util.zip` and the manifest with the platform's `org.json` (no new dependency). The manifest rules and entry-name checks are plain Kotlin in `domain/backup/` (`BackupRules`, `BackupEntries`, `BackupFileName`). A restore closes Room and swaps files by renaming, then restarts the process (`AppRestarter`: `Intent.makeRestartActivityTask` and `Runtime.exit(0)`); `SettingsStore` keeps a one-time `RestoreNotice` for the restarted app.

**ADR-15 No network.** The manifest declares no `INTERNET` permission. Android's automatic cloud backup never copies shop data: `android:allowBackup="false"` (API 26-30) and `data_extraction_rules.xml` excluding every domain from cloud backup (API 31+). Phone-to-phone transfer on API 31+ stays allowed, since it never leaves the owner's devices. The app's own backup (ADR-14) is the main backup path. **Changed by ADR-19 (2026-12-19):** the app now declares `INTERNET`, used only by the automatic Google Drive backup after the owner turns it on; every other feature still works offline and sends nothing.

**ADR-16 Navigation start.** The nav graph always starts on হোম so the bottom tabs keep হোম as their root. Without a session, `MainActivity` replaces it with the login screen on a fresh start (`action_global_login`, which clears the back stack). Login → হোম pops the login screen; logout uses the same global action. Secondary screens (e.g. সেটিংস) hide the tabs and show a labelled "← ফিরে যান" button.

**ADR-17 Edge-to-edge.** Android 15 forces edge-to-edge for `targetSdk 35`. The theme sets `android:windowOptOutEdgeToEdgeEnforcement` so layout and keyboard behaviour match API 26. This opt-out stops working at `targetSdk 36`; insets must be handled before raising targetSdk (risk R16).

**ADR-18 Continuous integration.** GitHub Actions (`.github/workflows/android.yml`) runs `testDebugUnitTest`, checks the committed Room schema matches the generated one, runs `lintDebug`, `assembleDebug`, checks the APK has no `INTERNET` permission, then installs the APK on API 26 and API 35 emulators and runs the login flow and, since M3, adds a product and checks it after a restart (`.github/scripts/emulator-smoke.sh`). CI tooling is not an app dependency. **Since ADR-19** the APK check is an allow-list (`.github/scripts/check-permissions.sh`: INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE and the app's own receiver permission), and a manual run with `apk_in_log` prints the debug APK as base64 so it can be fetched from the log.

**ADR-19 Automatic Google Drive backup (owner's request, 2026-12-19).** Daily at 12:00 AM and monthly on the 1st at 12:00 AM, older daily backups removed after a successful monthly one, to a Google account the owner picks (rules and limits in [07-backup-restore.md](07-backup-restore.md) 7.5). Choices: **WorkManager** (`androidx.work:work-runtime-ktx`) for the schedule, a one-time job at the next midnight plus an hourly catch-up check, both needing internet, because exact alarms need a special permission and still do not upload without a network; **Play services Authorization API** (`com.google.android.gms:play-services-auth`, `Identity.getAuthorizationClient`) for a `drive.file` access token, so the app sees only the files it made and never a password; the account is picked with `AccountManager.newChooseAccountIntent` (no `GET_ACCOUNTS`); **Drive REST v3 over `HttpURLConnection` and org.json** (`data/drive/DriveClient`, resumable upload) instead of the Google API client libraries, which would add several MB and their own HTTP stack. The rules are plain Kotlin (`domain/backup/AutoBackupPlan`); the run is `data/backup/AutoBackupRunner` (fake Drive and token in tests); settings and history are in `data/local/AutoBackupStore` (own SharedPreferences file, not in the backup). The developer must register an Android OAuth client in Google Cloud ([09-google-drive-setup.md](09-google-drive-setup.md)); without it the screen says the connection is not set up. Debug builds are signed with the committed test key `app/debug-test.keystore` so their SHA-1 matches that client and newer test builds install over older ones; the release key is never committed.

**ADR-20 Send the invoice to the customer's own number (owner's request, 2026-12-20).** ইনভয়েস বিস্তারিত shows "কাস্টমারের নম্বরে পাঠান" only when there is a number: a saved customer's number as it is now (a number added after the sale is used; a number taken off hides the button), otherwise the number saved with the sale; walk-in sales have none. The app sends nothing itself and needs no permission, no backend and no internet: it hands the invoice to an app on the phone, which opens with the customer and the invoice filled in, and the owner presses that app's own Send. Choices, shown only when the phone has them: **WhatsApp** and **WhatsApp Business** get the PDF (`ACTION_SEND`, `application/pdf`, the app's FileProvider URI with a read grant, the app's package, and the `jid` extra `8801711223344@s.whatsapp.net`, which opens that chat directly; a WhatsApp version that ignores it shows its own contact list, so the owner can still pick the customer); **SMS** gets a short text (`ACTION_SENDTO smsto:`, `sms_body`), because a text message cannot carry a file: shop name, invoice number, date, মোট and, when the PDF prints them (A18), জমা (paid at the sale plus later payments) and বাকি (left now), then the closing line; a cancelled invoice says it was cancelled and the money to hand back. Why not more: WhatsApp's public click-to-chat link carries text only, the WhatsApp Business API needs a server and a paid account, and MMS is rarely set up on Bangladeshi phones. WhatsApp needs a full mobile number: `domain/share/WhatsAppNumber` turns "01711223344" into "8801711223344" and refuses land lines and short numbers, which get SMS only, with a note. The manifest's `<queries>` names `com.whatsapp`, `com.whatsapp.w4b` and `SENDTO smsto:` so Android 11+ lets the app see them (no permission). Code: `share/CustomerSend` (intents, installed check), `share/InvoiceSmsText`, `InvoiceDetailViewModel.onSendToCustomer`. The CI emulator check installs `testing/fake-whatsapp` (package `com.whatsapp`, never shipped), which reads the PDF through the FileProvider and logs the chat id. The choices open only from the button, not by themselves after an invoice is saved. **Changed 2026-12-20 (owner):** SMS is off until the owner turns on "SMS-এ হিসাব পাঠানো" on সেটিংস (`data/local/SendSettingsStore`, its own preferences file, not in the backup). The send list always opens and its note says why a choice is missing (`share/SendChoiceRules`): "এই ফোনে WhatsApp নেই" when neither WhatsApp is installed, "এই নম্বরে WhatsApp নেই: এটি মোবাইল নম্বর নয়" for a land line or short number, and otherwise that the app cannot know beforehand whether the number has a WhatsApp account. That last check is not possible without a paid WhatsApp Business API account and a server, or the READ_CONTACTS permission (WhatsApp marks saved contacts that have an account), which the app does not ask for.

## 2.3 Build configuration
- Gradle Kotlin DSL, version catalog (`gradle/libs.versions.toml`), JDK 17, Gradle 8.11.1, AGP 8.7.3, Kotlin 2.0.21. Versions are pinned in the catalog; libraries are added to the catalog only in the milestone that first uses them (Room and KSP arrived in M2; recyclerview, exifinterface and lifecycle-viewmodel-savedstate in M3; room-testing comes with the first migration).
- `minSdk 26`, `targetSdk 35`, `compileSdk 35`, ViewBinding on, KSP for Room.
- Release: R8 minify + resource shrink. Signing (M11) is read from `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or from the environment variables `CHOTO_DOKAN_KEYSTORE`, `CHOTO_DOKAN_KEYSTORE_PASSWORD`, `CHOTO_DOKAN_KEY_ALIAS`, `CHOTO_DOKAN_KEY_PASSWORD`; the key and that file are ignored by git and never committed. Without them `assembleRelease` builds an unsigned APK. CI signs with a throwaway key made for each run, only to install the build on emulators. See [08-release-checklist.md](08-release-checklist.md).

## 2.4 Dependencies (complete list for v1)
| Purpose | Library |
|---|---|
| Core | androidx.core-ktx, appcompat, activity-ktx, fragment-ktx, constraintlayout, recyclerview |
| UI | com.google.android.material |
| Navigation | androidx.navigation fragment-ktx, ui-ktx |
| Lifecycle | lifecycle viewmodel-ktx, runtime-ktx, viewmodel-savedstate (declared directly since M3; it already came with fragment-ktx) |
| Database | room-runtime, room-ktx, room-compiler (KSP) |
| Async | kotlinx-coroutines-android |
| Image EXIF | androidx.exifinterface |
| Background schedule (ADR-19) | androidx.work:work-runtime-ktx |
| Google sign-in for Drive (ADR-19) | com.google.android.gms:play-services-auth |
| Tests | junit4, kotlinx-coroutines-test, room-testing, robolectric, androidx.test core/ext-junit |

Not used: Hilt, Compose, Retrofit, Glide/Coil, PDF libraries, DataStore, Firebase, Google API client libraries (Drive is called over plain HTTPS, ADR-19).

## 2.5 Package layout
```
com.chotodokan.app
├── ChotoDokanApp.kt, AppContainer.kt, AppRestarter.kt (M10)
├── data
│   ├── db        AppDatabase, Migrations.kt (no type converters needed so far)
│   ├── entity    ProductEntity, CustomerEntity, InvoiceEntity, InvoiceItemEntity, CustomerPaymentEntity, CalculationEntity
│   ├── dao       one DAO per aggregate
│   ├── repository ProductRepository, CustomerRepository, InvoiceRepository, CalculationRepository, WriteResult (M2); ReportRepository (M8: `ReportDao` totals as `ReportTotals`), BackupRepository (M10)
│   ├── local     ImageStore, SettingsStore, AutoBackupStore (ADR-19)
│   ├── backup    (M10) BackupManifestJson; AutoBackupRunner, AutoBackupScheduler + AutoBackupWorker (ADR-19)
│   └── drive     (ADR-19) DriveClient (Drive REST v3), DriveAuthorizer (Play services token)
├── domain        BanglaDigits, BanglaDates, PhoneNumbers, NameRules, money/ (MoneyFormatter, MoneyParser), invoice/ (InvoiceCalculator, InvoiceNumbers, InvoiceDraft, InvoiceFormValidator, QuantityInput, CancelReason, InvoiceDateFilter), product/ (ProductFormValidator, ProductUnits), customer/ (CustomerFormValidator, PaymentInputValidator, DueStatus), image/ (ImageSizing), pdf/ (InvoicePagination), voice/ (BanglaNumberParser, VoiceProductParser; M7), report/ (ReportPeriod, DayRange; M8), calculator/ (CalculatorEngine, CalculatorText; M9), backup/ (BackupManifest, BackupRules, BackupEntries, BackupFileName; M10), auth/
├── ui            auth, home, product, invoice, customer, report, calculator, backup, settings, common
│                 home/ (M8): HomeFragment + HomeViewModel (today's totals and মোট বাকি, live); report/ (M8): ReportFragment + ReportViewModel (period and picked days in SavedStateHandle)
│                 backup/ (M10): BackupFragment + BackupViewModel (the system save screen and file picker through Activity Result contracts)
│                 invoice/ (M5): InvoiceList, NewInvoice, InvoiceProductPicker, InvoiceCustomerPicker, InvoiceDetail, InvoiceCancel (fragment + ViewModel each; the pickers reuse the product and customer list ViewModels and return the pick through the new invoice screen's SavedStateHandle)
└── pdf           (M6) InvoicePdfContentFactory (texts from the invoice snapshot), InvoicePdfRenderer (PdfDocument + StaticLayout), InvoicePdfExporter (writes cacheDir/invoices/invoice-<number>.pdf; InvoicePdfMaker interface), InvoicePrintAdapter (PrintManager)
```

## 2.6 Error handling
- Repositories return `WriteResult<T>` for writes (`data/repository/WriteResult.kt`): `Success(value)` or `Failure(WriteError)`, where `WriteError` is `StorageFull`, `NotFound`, `Invalid(InvalidReason)`, `InvalidInvoice(InvoiceError)` or `Database(cause)`. ViewModels map failures to Bengali messages (e.g. "সংরক্ষণ করা যায়নি, আবার চেষ্টা করুন"). Reads return `Flow` or nullable values.
- `SQLiteFullException` → `StorageFull` → "ফোনে জায়গা নেই" message.
- Coroutine cancellation is never turned into a failure.
- Images and PDFs: failures never block saving the record itself. `ImageStore.importPhoto` returns `Saved(fileName)` or `Failed(ImageImportError)` (`UNREADABLE`, `STORAGE_FULL`, `TOO_LARGE`, `WRITE_FAILED`) and never throws; the form shows a Bengali message and keeps the rest of its input. The PDF export returns `PdfResult.Ready(file, pageCount, title)` or `Failed(PdfError)` (`NOT_FOUND`, `STORAGE_FULL`, `FAILED`, also for out of memory) and never throws; the detail screen shows a Bengali message.
