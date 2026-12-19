# 7. Backup and restore

## 7.1 Backup file
File name suggested to the user: `choto-dokan-backup-YYYY-MM-DD-HHmm.zip`, written via SAF `ACTION_CREATE_DOCUMENT` (MIME `application/zip`).

```
manifest.json
database/choto_dokan.db
product_images/<uuid>.jpg ...
```

`manifest.json`:
```json
{
  "format": "choto-dokan-backup",
  "formatVersion": 1,
  "appVersionCode": 1,
  "dbVersion": 1,
  "createdAt": 1765843200000,
  "counts": { "products": 120, "customers": 35, "invoices": 900, "images": 110 },
  "shop": { "name": "রহিম স্টোর", "address": "মিরপুর ১০, ঢাকা", "phone": "01711000000" },
  "pdf": { "paperSize": "A4", "showCustomerPhone": true, "showPaymentLines": true, "closingNote": "আবার আসবেন" }
}
```
`shop` (M10, A16) carries the shop details from `SettingsStore`; it is optional, and a blank field is left out. `pdf` (M11) carries the ইনভয়েস PDF choices: `paperSize` (`A4` or `A5`), `showCustomerPhone`, `showPaymentLines` and `closingNote` (left out while the app's own "কেনাকাটার জন্য ধন্যবাদ" is used; `""` means no closing line). It is optional: a backup without it leaves the phone's own choices as they are, and an unknown or missing value reads as the default. Rules for reading a backup (`domain/backup/BackupRules`, `BackupEntries`): `format` must be `choto-dokan-backup`; `formatVersion` above 1 or `dbVersion` above the app's means "made by a newer app"; counts and times must not be negative. An entry name that is absolute, has a `..`, `.` or empty part, a backslash, a colon or a control character refuses the whole file; photos must be named like `<uuid>.jpg`; other entries are skipped. Limits: 50,000 entries, 64 KB manifest, 1 GB database, 20 MB per photo, 4 GB in all.

## 7.2 Backup procedure
1. Run on `Dispatchers.IO` (not cancelled by leaving the screen); a progress line shows and the buttons and Back are held.
2. `PRAGMA wal_checkpoint(FULL)`, then, while holding Room's write lock, copy the DB file and its `-wal` to `cacheDir/backup/`. Open the copy on its own, fold the WAL in (`wal_checkpoint(TRUNCATE)`, `journal_mode=DELETE`) and run `PRAGMA integrity_check`; a damaged database is not backed up.
3. Write zip: manifest, DB copy, all `<uuid>.jpg` files in `product_images/`; sync the file before reporting success.
4. Store the "last backup" time in `SettingsStore`; show "ব্যাকআপ সফল হয়েছে" with the counts. On failure ("জায়গা নেই" or "লেখা যায়নি"), delete the half-written file where the place allows it.

## 7.3 Restore procedure
1. User picks a file via `ACTION_OPEN_DOCUMENT` (zip, also as other apps label zips).
2. Extract to `cacheDir/restore/` (reject entries with `..` or absolute paths — zip slip protection — and the limits in 7.1).
3. Validate: manifest rules (7.1); the DB passes `integrity_check` and `foreign_key_check`, its `user_version` equals the manifest's `dbVersion` and is ≤ current, the required tables exist, and a backup of the current version has the same Room schema identity. The counts shown come from the backup's own database.
4. Confirmation dialog (M10: after the check, so it can show what the file holds): "বর্তমান সব তথ্য মুছে এই ব্যাকআপের তথ্য আসবে। নিশ্চিত?" with the backup's date and counts. "না" deletes the unpacked copy.
5. Create an automatic safety backup of current data in `filesDir/safety_backup/` (only the latest kept: the database file as copied under the write lock, and the photos) and move the new files next to the old ones (`*.incoming`). Any failure up to here leaves the current data untouched and the app running.
6. Close the Room database. Delete `-wal`/`-shm`/`-journal`, rename the new `choto_dokan.db` into place; move `product_images/` aside and rename the new one into place. Put back the shop details and the ইনভয়েস PDF choices from the manifest; delete old invoice PDFs.
7. On failure during step 6, put the safety backup back. Save a one-time notice (restored, put back, or failed), then restart the app process (`MainActivity` with a clear task); the restarted app shows the notice. Room runs migrations if the backup is older.
8. Leftovers of a restore cut off by the app being killed are cleaned on the next restore check; photos moved aside and not yet replaced are moved back.

## 7.3a Bringing back the safety copy (M10, owner's request 2026-12-18)
Step 5 also writes `manifest.json` into `safety_backup/` (same format as 7.1: the time the copy was made, `dbVersion`, the shop details and the PDF choices; counts are left at 0 and read from the copy's database instead). When `safety_backup/` holds a database and a readable manifest, the ব্যাকআপ screen shows the copy's time and "আগের তথ্য ফিরিয়ে আনুন".
1. Copy the safety database (and its `-wal`) and its photos to `cacheDir/restore/`, so the copy itself is untouched until the swap works.
2. Run the checks of 7.3 step 3 on that copy. A missing or damaged copy is refused with "আগের তথ্যের কপিটি খোলা যায়নি, তাই ফেরানো গেল না। বর্তমান তথ্য যেমন ছিল তেমনই আছে।".
3. Ask "আগের তথ্য ফিরিয়ে আনবেন?" with the copy's time and counts.
4. Apply exactly as 7.3 steps 5 to 7. The data being replaced becomes the new safety copy, so the owner can switch back again. The notice after the restart is "আগের তথ্য ফিরে এসেছে। …".

## 7.4 Not supported
Merging two backups. Restoring straight from Drive inside the app: a Drive backup is restored through "রিস্টোর করুন", whose system file picker shows Google Drive (7.5).

## 7.5 Automatic Google Drive backup (owner's request 2026-12-19, ADR-19)
**What the owner asked:** a daily backup at 12:00 AM, a monthly backup on the 1st of each month at 12:00 AM, and after a successful monthly backup the earlier daily backup files deleted; the backups stored in Google Drive with an account that can be chosen and changed.

**Where:** ব্যাকআপ → "Google Drive-এ অটো ব্যাকআপ" (`AutoBackupFragment`). Off until the owner turns it on. Turning on: Android's own account chooser (`AccountManager.newChooseAccountIntent`, Google accounts only, no account permission needed), then Google's own screen to allow Drive access (Play services Authorization API, scope `drive.file`). "অ্যাকাউন্ট বদলান" does the same again; a different account starts its own history and folder (backups already in the old account stay there). "এখনই Drive-এ ব্যাকআপ নিন" runs one backup now. "অটো ব্যাকআপ বন্ধ করুন" cancels the plan; the account is remembered. The screen shows the account, the last daily and monthly backup times, and the last problem in words. The ব্যাকআপ screen shows one line: on (with the account) or off.

**What is uploaded:** exactly the manual backup zip (7.1, 7.2), made in `cacheDir/auto_backup/` and deleted after the upload. Name: `choto-dokan-daily-YYYY-MM-DD-HHmm.zip` or `choto-dokan-monthly-…`. Folder: "Choto Dokan backups" in the owner's My Drive (made by the app). Each file carries Drive `appProperties` `chotoDokan=backup`, `kind=daily|monthly`, `createdAt=<epoch ms>`; the folder carries `chotoDokan=backupFolder`. The clean-up goes by these tags, not by names.

**Schedule (WorkManager, `AutoBackupScheduler`):** Android gives ordinary apps no exact timer that survives Doze without the "Alarms & reminders" special permission, so:
- a one-time job set for the next local 12:00 AM (the phone's time zone; Asia/Dhaka for the owner), needing any internet connection;
- a periodic check every hour, also needing internet, which makes up a backup that is still owed and plans the next midnight job.
Both run `AutoBackupRunner`, which works from the history, not the clock: one daily backup per local day; on the first run of a month a monthly backup instead of the daily one (except in the month the auto backup was turned on). So a phone that is off or offline at midnight backs up as soon as it is on and online; a monthly backup missed on the 1st is made on the next run. **Timing limits:** usually within minutes of 12:00 AM; when the phone is idle and unplugged Android may hold background work until its next maintenance window (often within an hour, sometimes longer overnight); with battery saver or a phone maker's aggressive battery settings it can be later; force-stopping the app stops all its jobs until it is opened again. WorkManager keeps the plan across phone restarts.

**Retention:** after every successful upload, if a monthly backup exists, each daily backup made before the latest monthly one is moved to Drive's bin (Drive empties it after 30 days, so a mistake can still be undone there). Doing it after every success, not only right after the monthly one, means a clean-up that failed is done the next night. Monthly backups are kept; the owner deletes old ones in Drive by hand if space runs short. At most about 31 daily files exist at a time.

**Failure handling:** the zip is made only after a Drive token and the folder are ready. Every failure is recorded (`AutoBackupStore`) and shown on the screen: needs the owner (permission taken back or expired), not set up (no OAuth client, docs/09), no Play services, no internet, Drive full, other Drive error, phone storage full, backup not made. The hourly check tries again, at most 4 tries a day; the owner's "এখনই" always tries. A run cut off by Android leaves nothing behind but its cached zip, which the next run overwrites and deletes. A backup and a restore never run at the same time (one lock in `BackupRepository`); two auto runs never overlap (one lock in `AutoBackupRunner`).

**Restore from Drive:** ব্যাকআপ → "রিস্টোর করুন" → in the system file picker, Google Drive → Choto Dokan backups → the file. It is then checked and restored exactly as 7.3 (with the safety copy). This needs the Google Drive app (on almost every Android phone with Google).

**Kept on the phone, not in the backup:** the auto backup's account, times and Drive folder id are in their own preferences file (`choto_dokan_auto_backup`), so a restore does not turn the auto backup off or point it at another account.

**Owner's one-time Google setup:** [09-google-drive-setup.md](09-google-drive-setup.md).
