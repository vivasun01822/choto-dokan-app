# 9. Google Drive setup for the automatic backup (owner's steps)

The automatic Google Drive backup (ADR-19, [07-backup-restore.md](07-backup-restore.md) 7.5) signs in with Google. Google only lets an app ask for Drive access after its developer registers the app in Google Cloud. That registration is in the developer's Google account, so it is done by hand, once. Nothing from it is copied into the code: Google recognises the app by its package name and the SHA-1 fingerprint of the key that signed the APK.

Until this is done, the app shows "এই অ্যাপের জন্য Google Drive সংযোগ এখনো তৈরি হয়নি …" when someone turns the automatic backup on. Everything else in the app works as before.

The same steps are on the phone, in Bengali, at the bottom of ব্যাকআপ → Google Drive-এ অটো ব্যাকআপ, with the installed build's own package name and SHA-1 (read from the phone, so it is right for whichever key signed that APK) and a button that copies the SHA-1.

## 9.1 One-time setup in Google Cloud

1. Open <https://console.cloud.google.com/> with the Google account that will own the app's registration, and create a project (for example "Choto Dokan").
2. **APIs & Services → Library**: search for **Google Drive API** and press **Enable**.
3. **Google Auth Platform** (older consoles: **OAuth consent screen**):
   - **Branding**: app name "Choto Dokan" (or "ছোট দোকান"), a support email, the developer contact email.
   - **Audience**: user type **External**.
   - **Data access**: add the scope `https://www.googleapis.com/auth/drive.file` ("See, edit, create, and delete only the specific Google Drive files you use with this app"). It is a non-sensitive scope, so Google does not need to review the app for it.
4. **Clients → Create client → Android**:
   - Package name: `com.chotodokan.app`
   - SHA-1 certificate fingerprint of the **test builds** (debug APKs, signed with `app/debug-test.keystore`):
     `A9:E9:13:F1:4C:FF:25:A9:D0:A6:CC:99:0D:CE:13:B9:5F:31:B7:AA`
5. When the app is released with the real key ([08-release-checklist.md](08-release-checklist.md)), create a **second Android client** with the same package name and the release key's SHA-1:
   `keytool -list -v -keystore <release.jks> -alias <alias>`.
   If the app is ever published through Google Play with Play App Signing, use the SHA-1 of the **app signing key** shown in Play Console instead.

No client ID, secret or JSON file is needed in the app.

## 9.2 Who can sign in

- While the app's publishing status is **Testing** (**Audience** page), only the Google accounts added there as **test users** can allow Drive access, and Google may ask them to allow it again after about 7 days. The app then shows "Google Drive-এ রাখার অনুমতি আবার দিতে হবে …" and the owner taps **অ্যাকাউন্ট বদলান** and picks the same account.
- For daily use, press **Publish app** (status **In production**). With only the `drive.file` scope no review by Google is required, and the permission then stays until the owner removes it.

## 9.3 Checking it on the phone

1. Install the test build (`app-debug.apk`).
2. ব্যাকআপ → **Google Drive-এ অটো ব্যাকআপ** → **অ্যাকাউন্ট বেছে অটো ব্যাকআপ চালু করুন**, pick the Google account, and allow Google Drive access on Google's screen.
3. Tap **এখনই Drive-এ ব্যাকআপ নিন**. Within a few minutes (with internet) the screen shows "শেষ দৈনিক ব্যাকআপ: …", and Google Drive has a folder **Choto Dokan backups** with `choto-dokan-daily-YYYY-MM-DD-HHmm.zip`.
4. To check a restore: ব্যাকআপ → **রিস্টোর করুন** → in the file picker open Google Drive → Choto Dokan backups → pick the newest file.

## 9.4 If it does not work

| What the screen says | Usual cause |
|---|---|
| Google Drive সংযোগ এখনো তৈরি হয়নি | No Android client with this package name and this APK's SHA-1, or the Drive API is not enabled (9.1). A build signed with another key needs its own client. |
| অনুমতি দেওয়া হয়নি | The owner pressed Cancel on Google's screen, or Google showed "Access blocked" because the account is not a test user while the app is in Testing. |
| Google অনুমতি দিতে পারেনি, with "Google-এর কোড: N" | Any other refusal. Google's status code is shown so it can be looked up (for example 8 internal error, 5 invalid account). Check the SHA-1, the Drive API and the test users. |
| Google Play সার্ভিস নেই | The phone has no Google Play services (some phones sold without Google apps). The automatic backup cannot work there; the manual backup still can. |
| ইন্টারনেট না থাকায় … | No internet at the time; the hourly check tries again (up to 4 times a day). |
| Google Drive-এ জায়গা নেই | The account's 15 GB (or its plan) is full; monthly backups are kept, so old ones can be deleted by hand in Drive. |
