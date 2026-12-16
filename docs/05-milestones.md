# 5. Milestones

Each milestone follows: read requirements → review code → plan → list risks → implement → unit tests → run tests → review → fix → update docs.
A milestone is done only when all its acceptance criteria pass. The next one does not start before that.

## M0 — Documentation and architecture ✅
Requirements, architecture, schema, navigation, milestones, risks, backup design (this folder).

## M1 — Project skeleton and login ✅ (awaiting owner review)
Tasks: Gradle project (Kotlin DSL, version catalog, minSdk 26), theme with large type scale, Noto Sans Bengali font, `strings.xml` in Bengali, `ChotoDokanApp` + `AppContainer`, `MainActivity` with nav graph and 4-tab bottom navigation (placeholder screens), login screen, `SettingsStore` session flag, CI-friendly `./gradlew test`.
Acceptance: app builds and installs on API 26 and API 35; wrong login shows Bengali error; correct login opens হোম and survives restart; logout returns to login; no INTERNET permission in merged manifest.
Tests: `AuthValidator` unit tests.
Verification (done): `AuthValidatorTest`, `SettingsStoreTest`, `LoginViewModelTest`, and Robolectric `MainActivityFlowTest` on API 26 and 35 (wrong login, login → হোম, restart, tabs, logout, no INTERNET permission). On GitHub Actions: lint, debug APK, `aapt2` permission check, and an install-and-login smoke test on API 26 and API 35 emulators (`.github/scripts/emulator-smoke.sh`).
Not yet checked: a real low-end API 26 phone, font scale 1.3 (planned for M11), release (R8) build.

## M2 — Data layer and domain utilities ✅ (awaiting owner review)
Tasks: all entities, DAOs, `AppDatabase` v1 with schema export, repositories (no UI), `MoneyFormatter`, `MoneyParser`, `BanglaDigits`, `InvoiceCalculator`.
Acceptance: schema JSON committed; invoice create/cancel are transactional; no delete methods on protected tables.
Tests: Robolectric DAO tests (insert/query, FK enforcement), transaction rollback test, money/digit formatting tests, calculator edge cases (zero, large amounts, discount > subtotal rejected).
Built: 6 entities, 5 DAOs (`ProductDao`, `CustomerDao`, `InvoiceDao`, `PaymentDao`, `CalculationDao`), `AppDatabase` v1, repositories for products, customers (due and payments), invoices and calculator history, `WriteResult` error type, and domain helpers `BanglaDigits`, `MoneyFormatter`, `MoneyParser`, `InvoiceCalculator`, `InvoiceNumbers`, `PhoneNumbers`. `ReportRepository` and `BackupRepository` are left to M8 and M10, where their rules are defined.
Verification (done): plain-JVM tests for every domain helper; Robolectric tests on API 26 and 35 for every DAO, foreign keys (including `RESTRICT` against raw SQL deletes), invoice create/cancel rollback (simulated failure mid-transaction), storage-full mapping, snapshots after a product price change, invoice numbering per year, dues and payment limits, payments voided by a cancelled invoice (A9) and the refund amount; `SchemaTest` compares the committed schema JSON with the live database; `NoDeleteMethodsTest` checks protected DAOs. On GitHub Actions: all unit tests, schema-up-to-date check, lint, debug APK, permission check, install-and-login on API 26 and 35 emulators.
Not yet checked: queries on a real Android 8.0 SQLite (risk R18; the emulator check does not open the database yet), performance with 5,000 invoices (M8).

## M3 — Products ✅ (awaiting owner review)
Tasks: list with search, add/edit form, archive, `ImageStore` (downscale, EXIF, delete old), camera and gallery pick through `FileProvider`, placeholder for missing images.
Acceptance: product with photo saved and shown after restart; editing price does not change existing data; deleting the image file manually shows placeholder without crash; works on API 26.
Tests: `ProductFormValidator`, `ImageStore` sizing logic, repository tests.
Built: পণ্য tab with search (kept across process death), rows with photo or placeholder, name and "৳১২০ / পিস"; "সরানো পণ্য দেখুন" list; add/edit form (photo, name, বিক্রি দাম, কেনা দাম, unit buttons, below-cost warning, Bengali field errors, note that price changes do not affect old invoices); archive with confirmation and restore. `ProductFormValidator`, `ProductUnits`, `ImageSizing` (sample size, scaled size, EXIF orientation) in `domain/`; `ImageStore` in `data/local` (camera `FileProvider` URI in `cacheDir/camera/`, import from camera or gallery, 1024 px JPEG 80 written via a temporary file, previews, delete). `ProductRepository.update` deletes a replaced or removed photo after the row is saved. Decisions A10 (cost price required, ০ allowed) and A11 (unit list) were confirmed by the owner; see [01-requirements.md](01-requirements.md).
Verification (done): plain-JVM tests for `ProductFormValidator` and `ImageSizing`; Robolectric tests on API 26 and 35 with real JPEG decoding for `ImageStore` (shrinking, portrait, no enlarging, EXIF 90°/270° upright, not-a-picture, empty camera file, missing source, previews, deleted and corrupt files, `FileProvider` capture), `ProductRepository` photo handling (replace, remove, keep, failed writes keep files, archive keeps photo), `ProductFormViewModel` (validation, saving in paisa, edit, archive/restore, gallery and camera photos, camera "cancelled" but photo written, no camera app, photo never saved is deleted, process death keeps photo and unit) and screen flows in `ProductFlowTest` (add through the form and see it after restart, photo shown after restart, file deleted by hand → placeholder in list and "ছবি পাওয়া যায়নি" on the form, search, archive and restore). "Editing price does not change existing data" is covered by `InvoiceRepositoryTest` (snapshot after a product price change, M2). On GitHub Actions: all unit tests, schema check, lint, debug APK, permission check, and on API 26 and API 35 emulators: login, add a product through the form, see it after a restart (this also runs the database on Android 8.0's SQLite, risk R18).
Not yet checked: taking a photo with a real camera app and picking from a real gallery app (the CI emulators run without a camera; camera and gallery are covered only by Robolectric tests that feed files through the same code); photo memory use on a low-RAM phone; photos taken for a form that is closed by process death without saving stay on disk as unused files (small; a clean-up can be added with backup in M10).

## M4 — Customers and dues
Tasks: list with search and due, add/edit/archive, detail with invoice and payment history (payments on a cancelled invoice shown as void), record payment.
Acceptance: due shown correctly; payment above due is rejected with message; archived customers hidden from list but visible on old invoices.
Tests: due calculation, payment validation.

## M5 — Invoices
Note: `InvoiceCalculator`, invoice numbering and the transactional create/cancel already exist from M2; M5 adds the screens and shows the amount to hand back when an invoice is cancelled (A9).
Tasks: new invoice flow (customer or walk-in, product picker with search, quantity − / +, editable line price, discount, paid amount), save in one transaction, list with filters, detail view, cancel with reason and confirmation.
Acceptance: totals correct to the paisa; changing a product price later leaves old invoices unchanged; cancelled invoices remain visible and are excluded from due; walk-in invoice must be fully paid; invoice numbers unique and sequential per year.
Tests: `InvoiceCalculator`, number generation, snapshot integrity, cancel rules.

## M6 — Invoice PDF
Tasks: `InvoicePdfRenderer` (A4, shop header, items table, totals, due, cancelled watermark), share via `FileProvider`, print via `PrintManager`.
Acceptance: Bengali conjuncts render correctly in PDF on API 26 and latest; 50-line invoice paginates; PDF opens in common viewers and WhatsApp.
Tests: pagination/row-layout logic unit tests; manual visual check documented.

## M7 — Voice product entry
Tasks: "বলে লিখুন" button, `RecognizerIntent` (bn-BD, prefer offline), `BanglaNumberParser` (digits and words up to lakhs, e.g. "একশো বিশ", "দেড়শো", "সাড়ে তিনশো"), `VoiceProductParser` (name + price, optional টাকা/পয়সা), graceful fallback.
Acceptance: common phrases fill the form correctly; user always confirms; no crash when no recognizer exists.
Tests: table-driven parser tests (≥ 40 phrases).

## M8 — Reports
Tasks: today / this month / custom range; invoices count, sales, discount, cost, profit, dues created, dues collected; dashboard cards.
Acceptance: numbers match a hand-calculated fixture; cancelled invoices excluded; 5,000 invoices load in < 1 s.
Tests: report DAO queries with fixture data.

## M9 — Calculator and history
Tasks: `CalculatorEngine` (left-to-right with × ÷ precedence, decimal, divide-by-zero message), big-key UI, save on "=", history list, clear history with confirmation.
Acceptance: results correct; history persists; Bengali digits shown.
Tests: engine unit tests.

## M10 — Backup and restore
Tasks: as specified in [07-backup-restore.md](07-backup-restore.md).
Acceptance: backup → uninstall → reinstall → restore brings back all data and photos; corrupted/foreign file is rejected with a clear message and current data untouched; older-version backup migrates.
Tests: zip/manifest validation, round-trip test with Robolectric.

## M11 — Settings, polish and release
Tasks: shop info settings used by PDF, about/version, accessibility pass (font scale 1.3, TalkBack labels), API 26 emulator pass of every flow, R8 release build, release checklist.
Acceptance: all flows pass on API 26 and API 35; release APK < 10 MB; no lint errors.
