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
  "counts": { "products": 120, "customers": 35, "invoices": 900, "images": 110 }
}
```

## 7.2 Backup procedure
1. Run on `Dispatchers.IO`, show a progress dialog.
2. `PRAGMA wal_checkpoint(FULL)` so the main DB file holds all data.
3. Copy the DB file to a temp file, open read-only, run `PRAGMA integrity_check` on the copy.
4. Write zip: manifest, DB copy, all files in `product_images/`.
5. Store the "last backup" time in `SettingsStore`; show "ব্যাকআপ সফল হয়েছে".

## 7.3 Restore procedure
1. User picks a file via `ACTION_OPEN_DOCUMENT`; confirmation dialog: "বর্তমান সব তথ্য মুছে এই ব্যাকআপের তথ্য আসবে। নিশ্চিত?"
2. Extract to `cacheDir/restore/` (reject entries with `..` or absolute paths — zip slip protection).
3. Validate: `format` matches, `dbVersion ≤ current`, DB opens and passes `integrity_check`, required tables exist.
4. Create an automatic safety backup of current data in `filesDir/safety_backup/` (only the latest kept).
5. Close the Room database. Replace `choto_dokan.db` and delete `-wal`/`-shm`; replace `product_images/` (via rename of temp dir).
6. Restart the app process (relaunch `MainActivity` with a clear task). Room runs migrations if the backup is older.
7. On any failure before step 5, current data is untouched; on failure during step 5, restore from the safety backup.

## 7.4 Not supported
Merging two backups, automatic scheduled backups, cloud upload (the user may choose a Drive folder in the SAF picker, which is handled by the Drive app, not by Choto Dokan).
