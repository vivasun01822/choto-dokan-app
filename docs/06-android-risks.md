# 6. Android compatibility and technical risks

| # | Risk | Impact | Mitigation |
|---|---|---|---|
| R1 | Bengali speech recognition needs Google app / speech services; offline Bengali pack often not installed | Voice entry fails or needs internet | Use `RecognizerIntent`, check `resolveActivity` first; `EXTRA_PREFER_OFFLINE`; clear message and typing fallback; Settings note explaining how to download the Bengali offline pack. Voice is a convenience, never required |
| R2 | Recognized text varies (digits vs words, "১২০" vs "একশো বিশ", English digits) | Wrong price | Robust `BanglaNumberParser`; always show the filled form for confirmation; extensive table-driven tests |
| R3 | Bengali shaping in PDF (conjuncts, vowel signs) | Broken text in invoices | Draw with `StaticLayout` + bundled Noto Sans Bengali (platform HarfBuzz shaping); visual test on API 26 and latest |
| R4 | Low-RAM API 26 phones, large camera photos (12+ MP) | OOM crashes | Decode with `inSampleSize`, max 1024 px; RecyclerView thumbnails decoded at view size; no image library |
| R5 | Camera intent differences between OEMs; declaring CAMERA permission forces runtime request | Photo fails | Do not declare CAMERA; use `TakePicture` + `FileProvider`; handle `false` result; gallery as alternative |
| R6 | EXIF orientation ignored by some cameras | Sideways photos | Apply rotation via `androidx.exifinterface` before saving |
| R7 | Scoped storage (API 29+) vs API 26 storage model | Backup can't be written | Use SAF (`CreateDocument`/`OpenDocument`) on all versions; no storage permissions |
| R8 | Restore replaces an open database | Corruption / crash | Validate in temp dir; close Room; replace files including `-wal`/`-shm`; restart app; automatic safety backup before restore |
| R9 | Process death mid-flow (new invoice in progress) | Lost unsaved invoice | Keep draft in `SavedStateHandle`; DB writes are atomic so no half-saved invoices |
| R10 | Large system font scale / small screens (480×800) | Clipped text | Wrap-content layouts, scrollable forms, test at 1.3× font scale on small emulator |
| R11 | Bengali digits from keyboard input | Parse errors | `MoneyParser` accepts both ASCII and Bengali digits |
| R12 | Accidental data loss (phone lost/reset) | All records gone | Home screen reminder if last backup > 7 days; backup to SD card or Drive app via SAF |
| R13 | Weak fixed-password security | Anyone with password can open | Documented as a convenience lock; no sensitive personal data stored |
| R14 | Build environment: the cloud container has no Android SDK and `dl.google.com` (SDK and Google Maven) is not in its network allowlist | Cannot build or run Android tests there | Since M1 the Android build, Robolectric tests, lint and emulator checks run on GitHub Actions (ADR-18); from M2 the run results and logs are read back through the GitHub API. In the container only plain-JVM `domain/` tests can run. Allowing `dl.google.com` would make local builds possible |
| R15 | Room/KSP/AGP version compatibility with minSdk 26 | Build failures | Pin versions in the catalog; minSdk 26 is supported by all current AndroidX libraries |
| R16 | Android 15 edge-to-edge enforcement (`targetSdk 35`) draws under the status and navigation bars | Toolbar or bottom tabs hidden behind system bars | Opt out in the theme (ADR-17); the opt-out ends at `targetSdk 36`, so handle window insets before raising targetSdk |
| R17 | Pinned library versions are stable but not the newest | Missing fixes; Play may later require a higher targetSdk | Upgrade in a dedicated step with CI green before and after; never mid-milestone |
| R18 | Robolectric database tests use the build machine's SQLite, not the SQLite 3.18 of Android 8.0 | A query that passes tests could fail on an old phone | Keep SQL to features in SQLite 3.18 (no window functions, `UPSERT`, `RETURNING`); exercise the database on the API 26 emulator once screens use it (M3 on) |
