# 8. Release checklist

What to do before giving an APK to a shop owner (M11). Each line is checked by hand unless it
says CI. CI is the workflow in `.github/workflows/android.yml`.

## 8.1 Before building
- [ ] Every milestone pull request is merged into `main` and CI on `main` is green (CI).
- [ ] `versionCode` is one higher than the last APK given out and `versionName` is updated
      (`app/build.gradle.kts`). The first release is 1.0 (1). সেটিংস shows it as "সংস্করণ: ১.০ (১)".
- [ ] The database version did not change, or the new version has a migration and a migration
      test, and its schema JSON is committed (`app/schemas`, CI checks it is up to date).
- [ ] An older backup still restores into the new version (07-backup-restore.md).

## 8.2 The signing key
- [ ] One release key, made once and kept for the life of the app: Android only installs an
      update signed with the same key. Losing it means users must uninstall (and lose data unless
      they have a backup) to get a new version.
- [ ] Keep the `.jks` file and its passwords in two safe places off the build computer (for
      example a password manager and an offline copy). Never commit them: `*.jks`, `*.keystore`
      and `keystore.properties` are in `.gitignore`.
- [ ] To make the key once (any computer with Java):
      `keytool -genkeypair -keystore choto-dokan-release.jks -alias choto-dokan -keyalg RSA -keysize 4096 -validity 10000`
- [ ] `keystore.properties` in the project root (not committed):
      ```
      storeFile=/full/path/to/choto-dokan-release.jks
      storePassword=...
      keyAlias=choto-dokan
      keyPassword=...
      ```
      or the environment variables `CHOTO_DOKAN_KEYSTORE`, `CHOTO_DOKAN_KEYSTORE_PASSWORD`,
      `CHOTO_DOKAN_KEY_ALIAS`, `CHOTO_DOKAN_KEY_PASSWORD`.

## 8.3 Build and check
- [ ] `./gradlew clean testDebugUnitTest lintDebug assembleRelease` passes (lint: no errors).
- [ ] `app/build/outputs/apk/release/app-release.apk` is under 10 MB (CI checks the same build).
- [ ] `apksigner verify --print-certs app-release.apk` shows your key, not the CI test key
      ("CN=Choto Dokan CI test key"; an APK from CI must never be given out).
- [ ] No INTERNET permission and not debuggable (CI checks with `aapt2`).
- [ ] Keep `app/build/outputs/mapping/release/mapping.txt` with the APK: it turns a crash report
      from the shrunk build back into readable class names.

## 8.4 On a real phone (Android 8 or newer, Bengali voice if possible)
- [ ] Install the release APK over the previous version, if there is one (not after uninstalling): the data stays.
- [ ] Log in, then on সেটিংস enter the shop's name, address and phone and save.
- [ ] Add a product with a photo, a customer, an invoice; share the PDF to WhatsApp and print or
      save it: the shop details are at the top and the Bengali text is correct.
- [ ] রিপোর্ট, হিসাব and voice entry ("বলে লিখুন") work; without internet too, after the
      Bengali offline pack is downloaded (steps on সেটিংস).
- [ ] Phone text size at its largest common setting (1.3×): every screen readable, nothing cut.
- [ ] Take a backup to Google Drive or a memory card, restore it, and check the data is back.
- [ ] Log out and in again.

## 8.5 Giving it out
- [ ] Give the APK with a short note in Bengali: how to install from a file, to take a backup
      regularly and keep it off the phone, and who to call.
- [ ] The bundled font is Noto Sans Bengali under the SIL Open Font License; its notice is in the
      font files and the credit is on সেটিংস. No other third-party content ships in the app.
