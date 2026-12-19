package com.chotodokan.app.data.repository

import android.annotation.SuppressLint
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.chotodokan.app.data.backup.BackupManifestJson
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.local.RestoreNotice
import com.chotodokan.app.data.local.SettingsStore
import com.chotodokan.app.data.local.ShopInfo
import com.chotodokan.app.domain.pdf.PdfSettings
import com.chotodokan.app.domain.backup.BackupCounts
import com.chotodokan.app.domain.backup.BackupEntries
import com.chotodokan.app.domain.backup.BackupEntry
import com.chotodokan.app.domain.backup.BackupManifest
import com.chotodokan.app.domain.backup.BackupRules
import com.chotodokan.app.domain.backup.BackupShop
import com.chotodokan.app.domain.backup.ManifestProblem
import com.chotodokan.app.pdf.InvoicePdfExporter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Why a backup could not be written. */
enum class BackupError {
    /** No room on the phone or in the place the file is being saved. */
    STORAGE_FULL,

    /** The file could not be written (the place refused it, or the write broke off). */
    WRITE_FAILED,

    /** The app's own database failed SQLite's integrity check, so no backup was made from it. */
    DATABASE_DAMAGED,
}

sealed interface BackupResult {
    data class Saved(val counts: BackupCounts, val savedAt: Long) : BackupResult
    data class Failed(val error: BackupError) : BackupResult
}

/** Why a picked file cannot be restored. In every case the current data is untouched. */
enum class RestoreError {
    /** The file could not be opened or read. */
    CANNOT_OPEN,

    /** Not a Choto Dokan backup, or a damaged one. */
    NOT_A_BACKUP,

    /** Made by a newer version of the app. */
    NEWER_VERSION,

    /** No room on the phone to unpack it, or for the safety copy. */
    STORAGE_FULL,

    /** Anything else that stopped the restore before the data was replaced. */
    FAILED,
}

/**
 * A checked backup, unpacked in `cacheDir/restore/` and waiting for the owner's "হ্যাঁ".
 * [counts] are read from the backup's own database, not taken from its manifest.
 */
data class StagedRestore(
    val directory: File,
    val createdAt: Long,
    val dbVersion: Int,
    val counts: BackupCounts,
    val shop: BackupShop?,
    /** The invoice PDF choices in the backup (M11), or null for an older backup. */
    val pdf: PdfSettings? = null,
    /** True when this is the safety copy kept before the last restore, not a picked file. */
    val fromSafetyCopy: Boolean = false,
)

sealed interface RestoreCheckResult {
    data class Ready(val staged: StagedRestore) : RestoreCheckResult
    data class Rejected(val error: RestoreError) : RestoreCheckResult
}

sealed interface RestoreApplyResult {
    /** The current data was never touched and the database is still open; the app goes on. */
    data class NotStarted(val error: RestoreError) : RestoreApplyResult

    /** The backup's data is in place. The app must restart now. */
    data object Restored : RestoreApplyResult

    /** Replacing failed; the data from before was put back. The app must restart now. */
    data object RolledBack : RestoreApplyResult

    /** Replacing failed and the old data could not be put back fully. The app must restart now. */
    data object Failed : RestoreApplyResult
}

/** What the backup screen needs; [BackupRepository] in the app, a fake in ViewModel tests. */
interface BackupOperations {
    fun lastBackupAt(): Long?
    suspend fun createBackup(target: Uri): BackupResult
    suspend fun prepareRestore(source: Uri): RestoreCheckResult
    suspend fun applyRestore(staged: StagedRestore): RestoreApplyResult
    fun discard(staged: StagedRestore)

    /** When the safety copy kept before the last restore was made, or null when there is none. */
    suspend fun safetyCopyAt(): Long?

    /** Checks the safety copy like a picked backup, ready for [applyRestore] after the owner's "হ্যাঁ". */
    suspend fun prepareSafetyRestore(): RestoreCheckResult
}

/** File renames, replaceable in tests to make a step fail on purpose. */
fun interface FileMover {
    fun rename(from: File, to: File): Boolean
}

/**
 * Backup and restore (Milestone 10, ADR-14, docs/07-backup-restore.md).
 *
 * Backup: a consistent copy of the database is taken while holding the write lock (so nothing
 * changes mid-copy), checked with `integrity_check` and written into a zip with `manifest.json`
 * and every product photo, through a Storage Access Framework URI the owner picked.
 *
 * Restore: the picked zip is unpacked into `cacheDir/restore/` (unsafe names reject the whole
 * file), its manifest and database are checked, and only then does the owner confirm. Applying
 * first copies the current data to `filesDir/safety_backup/` (only the latest kept), then closes
 * Room and swaps in the new database and photo folder by renaming. If the swap fails, the safety
 * copy is put back. After [applyRestore] returns anything but [RestoreApplyResult.NotStarted],
 * the database is closed and the caller must restart the app.
 *
 * The safety copy can also be brought back on its own ([prepareSafetyRestore], then
 * [applyRestore]), for an owner who restored the wrong file. That is a restore like any other, so
 * the data it replaces becomes the new safety copy.
 */
class BackupRepository(
    context: Context,
    private val database: AppDatabase,
    private val settingsStore: SettingsStore,
    private val databaseFile: File = context.getDatabasePath(AppDatabase.FILE_NAME),
    private val imagesDirectory: File = File(context.filesDir, ImageStore.DIRECTORY),
    private val clock: () -> Long = System::currentTimeMillis,
    private val fileMover: FileMover = FileMover { from, to -> from.renameTo(to) },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BackupOperations {

    private val appContext = context.applicationContext
    private val filesDir: File = imagesDirectory.parentFile ?: appContext.filesDir
    private val workDirectory = File(appContext.cacheDir, WORK_DIRECTORY)
    private val restoreDirectory = File(appContext.cacheDir, RESTORE_DIRECTORY)
    private val safetyDirectory = File(filesDir, SAFETY_DIRECTORY)

    override fun lastBackupAt(): Long? = settingsStore.lastBackupAt()

    // ---------------------------------------------------------------- backup

    override suspend fun createBackup(target: Uri): BackupResult = withContext(ioDispatcher + NonCancellable) {
        // The automatic Drive backup (ADR-19) may start while the owner is on this screen.
        dataLock.withLock { createBackupLocked(target) }
    }

    private suspend fun createBackupLocked(target: Uri): BackupResult {
        val result = try {
            writeBackup(target)
        } catch (e: NoSpaceException) {
            BackupResult.Failed(BackupError.STORAGE_FULL)
        } catch (e: DamagedDatabaseException) {
            BackupResult.Failed(BackupError.DATABASE_DAMAGED)
        } catch (e: IOException) {
            Log.w(TAG, "backup failed", e)
            BackupResult.Failed(if (isNoSpace(e)) BackupError.STORAGE_FULL else BackupError.WRITE_FAILED)
        } catch (e: SQLiteException) {
            Log.w(TAG, "backup failed", e)
            BackupResult.Failed(if (isNoSpace(e)) BackupError.STORAGE_FULL else BackupError.DATABASE_DAMAGED)
        } catch (e: SecurityException) {
            Log.w(TAG, "backup target refused", e)
            BackupResult.Failed(BackupError.WRITE_FAILED)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "backup target refused", e)
            BackupResult.Failed(BackupError.WRITE_FAILED)
        } finally {
            workDirectory.deleteRecursively()
        }
        if (result is BackupResult.Failed) deletePartialFile(target)
        return result
    }

    private suspend fun writeBackup(target: Uri): BackupResult {
        prepareFreshDirectory(workDirectory)
        val copy = File(workDirectory, AppDatabase.FILE_NAME)
        snapshotDatabase(copy)
        val info = finishCopy(copy)
        if (!info.integrityOk) throw DamagedDatabaseException()

        val images = currentImages()
        val now = clock()
        val shop = settingsStore.shopInfo()
        val manifest = BackupManifest(
            appVersionCode = appVersionCode(),
            dbVersion = info.userVersion,
            createdAt = now,
            counts = info.counts.copy(images = images.size),
            shop = BackupShop(shop.name, shop.address, shop.phone),
            pdf = settingsStore.pdfSettings(),
        )
        val output = appContext.contentResolver.openOutputStream(target, "w")
            ?: throw IOException("no output stream for the picked file")
        output.use { writeZip(it, manifest, copy, images) }
        settingsStore.setLastBackupAt(now)
        return BackupResult.Saved(manifest.counts, now)
    }

    private fun writeZip(output: OutputStream, manifest: BackupManifest, databaseCopy: File, images: List<File>) {
        val zip = ZipOutputStream(BufferedOutputStream(output, BUFFER_BYTES))
        fun entry(name: String, write: () -> Unit) {
            zip.putNextEntry(ZipEntry(name).apply { time = manifest.createdAt })
            write()
            zip.closeEntry()
        }
        entry(BackupRules.MANIFEST_ENTRY) { zip.write(BackupManifestJson.write(manifest).toByteArray(Charsets.UTF_8)) }
        entry(BackupRules.DATABASE_ENTRY) { databaseCopy.inputStream().use { it.copyTo(zip, BUFFER_BYTES) } }
        for (image in images) {
            entry(BackupRules.IMAGES_PREFIX + image.name) { image.inputStream().use { it.copyTo(zip, BUFFER_BYTES) } }
        }
        zip.finish()
        zip.flush()
        // Make sure the bytes reach the disk before we say "ব্যাকআপ সফল হয়েছে".
        (output as? FileOutputStream)?.fd?.sync()
        zip.close()
    }

    /** Removes a half-written backup file, so it is not mistaken for a good one later. */
    private fun deletePartialFile(target: Uri) {
        try {
            if (target.scheme == "content") {
                DocumentsContract.deleteDocument(appContext.contentResolver, target)
            } else if (target.scheme == "file") {
                target.path?.let { File(it).delete() }
            }
        } catch (e: Exception) {
            // Some places do not allow deleting; the file then stays, and the owner saw the error.
            Log.w(TAG, "could not delete the unfinished backup file", e)
        }
    }

    private fun currentImages(): List<File> =
        imagesDirectory.listFiles { file -> file.isFile && BackupEntries.isImageFileName(file.name) }
            ?.sortedBy { it.name }
            .orEmpty()

    // ---------------------------------------------------------------- restore: check

    override suspend fun prepareRestore(source: Uri): RestoreCheckResult = withContext(ioDispatcher) {
        cleanLeftovers()
        val result = try {
            prepareFreshDirectory(restoreDirectory)
            stage(source)
        } catch (e: NoSpaceException) {
            RestoreCheckResult.Rejected(RestoreError.STORAGE_FULL)
        } catch (e: NotABackupException) {
            Log.w(TAG, "not a backup: ${e.message}")
            RestoreCheckResult.Rejected(RestoreError.NOT_A_BACKUP)
        } catch (e: ZipException) {
            RestoreCheckResult.Rejected(RestoreError.NOT_A_BACKUP)
        } catch (e: EOFException) {
            RestoreCheckResult.Rejected(RestoreError.NOT_A_BACKUP)
        } catch (e: IllegalArgumentException) {
            // A zip entry name that is not valid UTF-8.
            RestoreCheckResult.Rejected(RestoreError.NOT_A_BACKUP)
        } catch (e: SQLiteException) {
            Log.w(TAG, "backup database unreadable", e)
            RestoreCheckResult.Rejected(if (isNoSpace(e)) RestoreError.STORAGE_FULL else RestoreError.NOT_A_BACKUP)
        } catch (e: SecurityException) {
            RestoreCheckResult.Rejected(RestoreError.CANNOT_OPEN)
        } catch (e: IOException) {
            Log.w(TAG, "backup file unreadable", e)
            RestoreCheckResult.Rejected(if (isNoSpace(e)) RestoreError.STORAGE_FULL else RestoreError.CANNOT_OPEN)
        }
        if (result !is RestoreCheckResult.Ready) restoreDirectory.deleteRecursively()
        result
    }

    private fun stage(source: Uri): RestoreCheckResult {
        val input = try {
            appContext.contentResolver.openInputStream(source)
        } catch (e: FileNotFoundException) {
            null
        } ?: return RestoreCheckResult.Rejected(RestoreError.CANNOT_OPEN)

        val stagedDatabase = File(restoreDirectory, AppDatabase.FILE_NAME)
        val stagedImages = File(restoreDirectory, ImageStore.DIRECTORY).apply { mkdirs() }
        val manifestText = input.use { unzip(it, stagedDatabase, stagedImages) }
        return checkStaged(manifestText, stagedDatabase, stagedImages, fromSafetyCopy = false)
    }

    /** The checks after unpacking, the same for a picked backup and for the safety copy. */
    private fun checkStaged(
        manifestText: String,
        stagedDatabase: File,
        stagedImages: File,
        fromSafetyCopy: Boolean,
    ): RestoreCheckResult {
        val manifest = BackupManifestJson.read(manifestText) ?: throw NotABackupException("manifest is not readable")
        when (BackupRules.check(manifest, AppDatabase.VERSION)) {
            ManifestProblem.NOT_A_BACKUP -> throw NotABackupException("manifest values")
            ManifestProblem.NEWER_VERSION -> return RestoreCheckResult.Rejected(RestoreError.NEWER_VERSION)
            null -> Unit
        }

        val info = finishCopy(stagedDatabase)
        if (!info.integrityOk) throw NotABackupException("integrity_check failed")
        if (info.userVersion > AppDatabase.VERSION) return RestoreCheckResult.Rejected(RestoreError.NEWER_VERSION)
        if (info.userVersion < 1 || info.userVersion != manifest.dbVersion) throw NotABackupException("user_version ${info.userVersion}")
        val missing = REQUIRED_TABLES - info.tables
        if (missing.isNotEmpty()) throw NotABackupException("missing tables $missing")
        if (!info.foreignKeysOk) throw NotABackupException("foreign_key_check failed")
        // A backup of this same version must match this app's schema exactly, or Room would refuse
        // to open it after the restart. An older version is migrated by Room instead.
        if (info.userVersion == AppDatabase.VERSION && info.identityHash != liveIdentityHash()) {
            throw NotABackupException("schema identity differs")
        }

        val imageCount = stagedImages.listFiles()?.size ?: 0
        return RestoreCheckResult.Ready(
            StagedRestore(
                directory = restoreDirectory,
                createdAt = manifest.createdAt,
                dbVersion = info.userVersion,
                counts = info.counts.copy(images = imageCount),
                shop = manifest.shop,
                pdf = manifest.pdf,
                fromSafetyCopy = fromSafetyCopy,
            ),
        )
    }

    /** Unpacks [input]; returns the manifest's text. Throws [NotABackupException] for a bad file. */
    private fun unzip(input: InputStream, stagedDatabase: File, stagedImages: File): String {
        var manifestText: String? = null
        var databaseSeen = false
        val seen = HashSet<String>()
        var totalBytes = 0L
        ZipInputStream(input.buffered(BUFFER_BYTES)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (!seen.add(name)) throw NotABackupException("duplicate entry")
                if (seen.size > MAX_ENTRIES) throw NotABackupException("too many entries")
                when (val kind = BackupEntries.classify(name)) {
                    BackupEntry.Unsafe -> throw NotABackupException("unsafe entry name")
                    BackupEntry.Folder, BackupEntry.Unknown -> Unit
                    BackupEntry.Manifest -> {
                        val bytes = readLimited(zip, MAX_MANIFEST_BYTES)
                        manifestText = String(bytes, Charsets.UTF_8)
                    }
                    BackupEntry.Database -> {
                        databaseSeen = true
                        totalBytes += copyLimited(zip, stagedDatabase, MAX_DATABASE_BYTES)
                    }
                    is BackupEntry.Image -> {
                        totalBytes += copyLimited(zip, File(stagedImages, kind.fileName), MAX_IMAGE_BYTES)
                    }
                }
                if (totalBytes > MAX_TOTAL_BYTES) throw NotABackupException("too large")
                zip.closeEntry()
            }
        }
        if (!databaseSeen) throw NotABackupException("no database")
        return manifestText ?: throw NotABackupException("no manifest")
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > limit) throw NotABackupException("manifest too large")
        }
        return out.toByteArray()
    }

    private fun copyLimited(input: InputStream, target: File, limit: Long): Long {
        var total = 0L
        writing {
            FileOutputStream(target).use { out ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > limit) throw NotABackupException("entry too large")
                    out.write(buffer, 0, read)
                }
            }
        }
        return total
    }

    override fun discard(staged: StagedRestore) {
        staged.directory.deleteRecursively()
    }

    // ---------------------------------------------------------------- restore: apply

    override suspend fun applyRestore(staged: StagedRestore): RestoreApplyResult = withContext(ioDispatcher + NonCancellable) {
        // Never swap the database while a backup (manual or automatic) is copying it.
        dataLock.withLock { applyRestoreLocked(staged) }
    }

    private suspend fun applyRestoreLocked(staged: StagedRestore): RestoreApplyResult {
        val stagedDatabase = File(staged.directory, AppDatabase.FILE_NAME)
        val stagedImages = File(staged.directory, ImageStore.DIRECTORY)
        val incomingDatabase = File(databaseFile.path + INCOMING_SUFFIX)
        val incomingImages = File(filesDir, ImageStore.DIRECTORY + INCOMING_SUFFIX)
        val newSafety = File(filesDir, SAFETY_DIRECTORY + INCOMING_SUFFIX)

        // Steps 1-4 (§7.3): everything that can fail without touching the current data.
        try {
            if (!stagedDatabase.isFile) throw IOException("staged backup is gone")
            prepareFreshDirectory(newSafety)
            snapshotDatabase(File(newSafety, AppDatabase.FILE_NAME))
            if (imagesDirectory.isDirectory) {
                writing { imagesDirectory.copyRecursively(File(newSafety, ImageStore.DIRECTORY), overwrite = true) }
            }
            writeSafetyManifest(newSafety)
            incomingDatabase.delete()
            moveOrCopy(stagedDatabase, incomingDatabase)
            incomingImages.deleteRecursively()
            if (stagedImages.isDirectory) moveOrCopy(stagedImages, incomingImages) else incomingImages.mkdirs()
            // Only the latest safety copy is kept.
            safetyDirectory.deleteRecursively()
            if (!fileMover.rename(newSafety, safetyDirectory)) throw IOException("could not keep the safety copy")
        } catch (e: Exception) {
            Log.w(TAG, "restore stopped before replacing data", e)
            newSafety.deleteRecursively()
            incomingDatabase.delete()
            incomingImages.deleteRecursively()
            staged.directory.deleteRecursively()
            val error = when {
                e is NoSpaceException -> RestoreError.STORAGE_FULL
                e is IOException && isNoSpace(e) -> RestoreError.STORAGE_FULL
                e is SQLiteException && isNoSpace(e) -> RestoreError.STORAGE_FULL
                else -> RestoreError.FAILED
            }
            return RestoreApplyResult.NotStarted(error)
        }

        // Step 5: close Room and swap. From here on the app must restart.
        database.close()
        val result = try {
            swapIn(incomingDatabase, incomingImages)
            staged.shop?.let { shop ->
                settingsStore.setShopInfo(ShopInfo(shop.name, shop.address, shop.phone))
            }
            staged.pdf?.let { settingsStore.setPdfSettings(it) }
            RestoreApplyResult.Restored
        } catch (e: Exception) {
            Log.e(TAG, "restore failed while replacing data; putting the old data back", e)
            if (rollBack()) RestoreApplyResult.RolledBack else RestoreApplyResult.Failed
        }
        incomingDatabase.delete()
        incomingImages.deleteRecursively()
        staged.directory.deleteRecursively()
        // Invoice PDFs made from the old data must not be shared again.
        File(appContext.cacheDir, InvoicePdfExporter.DIRECTORY).deleteRecursively()
        settingsStore.setRestoreNotice(
            when (result) {
                RestoreApplyResult.Restored -> if (staged.fromSafetyCopy) RestoreNotice.SAFETY_RESTORED else RestoreNotice.RESTORED
                RestoreApplyResult.RolledBack -> RestoreNotice.ROLLED_BACK
                else -> RestoreNotice.FAILED
            },
        )
        return result
    }

    private fun swapIn(incomingDatabase: File, incomingImages: File) {
        deleteDatabaseSidecars()
        if (!fileMover.rename(incomingDatabase, databaseFile)) throw IOException("could not put the new database in place")
        val old = File(filesDir, ImageStore.DIRECTORY + OLD_SUFFIX)
        old.deleteRecursively()
        if (imagesDirectory.exists() && !fileMover.rename(imagesDirectory, old)) {
            throw IOException("could not move the old photos aside")
        }
        if (!fileMover.rename(incomingImages, imagesDirectory)) throw IOException("could not put the new photos in place")
        old.deleteRecursively()
    }

    /** Puts the safety copy back after a failed swap. True if everything was put back. */
    private fun rollBack(): Boolean = try {
        val savedDatabase = File(safetyDirectory, AppDatabase.FILE_NAME)
        val savedWal = File(safetyDirectory, AppDatabase.FILE_NAME + WAL_SUFFIX)
        deleteDatabaseSidecars()
        val temporary = File(databaseFile.path + INCOMING_SUFFIX)
        savedDatabase.copyTo(temporary, overwrite = true)
        if (!temporary.renameTo(databaseFile)) throw IOException("could not put the old database back")
        if (savedWal.isFile) savedWal.copyTo(File(databaseFile.path + WAL_SUFFIX), overwrite = true)

        val old = File(filesDir, ImageStore.DIRECTORY + OLD_SUFFIX)
        if (old.isDirectory) {
            imagesDirectory.deleteRecursively()
            if (!old.renameTo(imagesDirectory)) throw IOException("could not put the old photos back")
        } else {
            val savedImages = File(safetyDirectory, ImageStore.DIRECTORY)
            imagesDirectory.deleteRecursively()
            if (savedImages.isDirectory) savedImages.copyRecursively(imagesDirectory, overwrite = true) else imagesDirectory.mkdirs()
        }
        true
    } catch (e: Exception) {
        Log.e(TAG, "could not put the old data back", e)
        false
    }

    // ---------------------------------------------------------------- the safety copy

    /** When the copy was made and the shop details of that moment, in the backup's own format. */
    private fun writeSafetyManifest(directory: File) {
        val shop = settingsStore.shopInfo()
        val manifest = BackupManifest(
            appVersionCode = appVersionCode(),
            dbVersion = AppDatabase.VERSION,
            createdAt = clock(),
            // Counted from the copy's own database when it is brought back.
            counts = BackupCounts(0, 0, 0, 0),
            shop = BackupShop(shop.name, shop.address, shop.phone),
            pdf = settingsStore.pdfSettings(),
        )
        writing { File(directory, BackupRules.MANIFEST_ENTRY).writeText(BackupManifestJson.write(manifest)) }
    }

    private fun safetyManifest(): BackupManifest? {
        if (!File(safetyDirectory, AppDatabase.FILE_NAME).isFile) return null
        val file = File(safetyDirectory, BackupRules.MANIFEST_ENTRY)
        return try {
            if (file.isFile) BackupManifestJson.read(file.readText()) else null
        } catch (e: IOException) {
            null
        }
    }

    override suspend fun safetyCopyAt(): Long? = withContext(ioDispatcher) { safetyManifest()?.createdAt }

    override suspend fun prepareSafetyRestore(): RestoreCheckResult = withContext(ioDispatcher) {
        cleanLeftovers()
        val result = try {
            val manifestFile = File(safetyDirectory, BackupRules.MANIFEST_ENTRY)
            val savedDatabase = File(safetyDirectory, AppDatabase.FILE_NAME)
            if (safetyManifest() == null) {
                RestoreCheckResult.Rejected(RestoreError.CANNOT_OPEN)
            } else {
                // Checked and applied from a copy in the cache, so the copy itself stays as it is
                // until the swap has worked.
                prepareFreshDirectory(restoreDirectory)
                val stagedDatabase = File(restoreDirectory, AppDatabase.FILE_NAME)
                val stagedImages = File(restoreDirectory, ImageStore.DIRECTORY).apply { mkdirs() }
                writing {
                    savedDatabase.copyTo(stagedDatabase, overwrite = true)
                    val savedWal = File(savedDatabase.path + WAL_SUFFIX)
                    if (savedWal.isFile) savedWal.copyTo(File(stagedDatabase.path + WAL_SUFFIX), overwrite = true)
                    val savedImages = File(safetyDirectory, ImageStore.DIRECTORY)
                    savedImages.listFiles { file -> file.isFile && BackupEntries.isImageFileName(file.name) }
                        ?.forEach { it.copyTo(File(stagedImages, it.name), overwrite = true) }
                }
                checkStaged(manifestFile.readText(), stagedDatabase, stagedImages, fromSafetyCopy = true)
            }
        } catch (e: NoSpaceException) {
            RestoreCheckResult.Rejected(RestoreError.STORAGE_FULL)
        } catch (e: NotABackupException) {
            Log.w(TAG, "safety copy unusable: ${e.message}")
            RestoreCheckResult.Rejected(RestoreError.NOT_A_BACKUP)
        } catch (e: SQLiteException) {
            Log.w(TAG, "safety copy database unreadable", e)
            RestoreCheckResult.Rejected(if (isNoSpace(e)) RestoreError.STORAGE_FULL else RestoreError.NOT_A_BACKUP)
        } catch (e: IOException) {
            Log.w(TAG, "safety copy unreadable", e)
            RestoreCheckResult.Rejected(if (isNoSpace(e)) RestoreError.STORAGE_FULL else RestoreError.CANNOT_OPEN)
        }
        if (result !is RestoreCheckResult.Ready) restoreDirectory.deleteRecursively()
        result
    }

    // ---------------------------------------------------------------- database files

    /**
     * Copies the database (and its WAL, if any) to [target] while holding the write lock, so
     * no write can land between the two files. The copy is a consistent snapshot; [finishCopy]
     * folds the WAL into it.
     */
    private fun snapshotDatabase(target: File) {
        listOf("", WAL_SUFFIX, SHM_SUFFIX, JOURNAL_SUFFIX).forEach { File(target.path + it).delete() }
        val db = database.openHelper.writableDatabase
        db.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        database.runInTransaction(
            Runnable {
                writing {
                    databaseFile.copyTo(target, overwrite = true)
                    val wal = File(databaseFile.path + WAL_SUFFIX)
                    if (wal.isFile && wal.length() > 0) wal.copyTo(File(target.path + WAL_SUFFIX), overwrite = true)
                }
            },
        )
    }

    private class CopyInfo(
        val integrityOk: Boolean,
        val foreignKeysOk: Boolean,
        val userVersion: Int,
        val tables: Set<String>,
        val identityHash: String?,
        val counts: BackupCounts,
    )

    /**
     * Opens a copied or unpacked database file on its own, folds any WAL into it, switches it to
     * a single-file journal and reads what the checks need.
     */
    private fun finishCopy(file: File): CopyInfo {
        val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS
        val db = SQLiteDatabase.openDatabase(file.path, null, flags)
        try {
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
            val integrity = db.rawQuery("PRAGMA integrity_check", null).use { c ->
                c.moveToFirst() && c.getString(0) == "ok" && c.count == 1
            }
            if (!integrity) return CopyInfo(false, false, 0, emptySet(), null, BackupCounts(0, 0, 0, 0))
            val foreignKeysOk = db.rawQuery("PRAGMA foreign_key_check", null).use { it.count == 0 }
            val userVersion = db.version
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { c ->
                buildSet { while (c.moveToNext()) add(c.getString(0)) }
            }
            val identityHash = if ("room_master_table" in tables) {
                db.rawQuery("SELECT identity_hash FROM room_master_table WHERE id = 42", null).use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            } else {
                null
            }
            fun count(table: String): Int =
                if (table in tables) db.rawQuery("SELECT COUNT(*) FROM $table", null).use { c -> c.moveToFirst(); c.getInt(0) } else 0
            return CopyInfo(
                integrityOk = true,
                foreignKeysOk = foreignKeysOk,
                userVersion = userVersion,
                tables = tables,
                identityHash = identityHash,
                counts = BackupCounts(count("products"), count("customers"), count("invoices"), images = 0),
            )
        } finally {
            db.close()
            listOf(WAL_SUFFIX, SHM_SUFFIX, JOURNAL_SUFFIX).forEach { File(file.path + it).delete() }
        }
    }

    private fun liveIdentityHash(): String? =
        database.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun deleteDatabaseSidecars() {
        listOf(WAL_SUFFIX, SHM_SUFFIX, JOURNAL_SUFFIX).forEach { File(databaseFile.path + it).delete() }
    }

    // ---------------------------------------------------------------- helpers

    private fun moveOrCopy(from: File, to: File) {
        if (fileMover.rename(from, to)) return
        writing { from.copyRecursively(to, overwrite = true) }
        from.deleteRecursively()
    }

    /** Leftovers of a restore that was interrupted (the app was killed), or of an old check. */
    private fun cleanLeftovers() {
        File(databaseFile.path + INCOMING_SUFFIX).delete()
        File(filesDir, ImageStore.DIRECTORY + INCOMING_SUFFIX).deleteRecursively()
        File(filesDir, SAFETY_DIRECTORY + INCOMING_SUFFIX).deleteRecursively()
        val old = File(filesDir, ImageStore.DIRECTORY + OLD_SUFFIX)
        // Photos moved aside but never put back: bring them back rather than lose them.
        if (old.isDirectory && !imagesDirectory.exists()) old.renameTo(imagesDirectory) else old.deleteRecursively()
    }

    private fun prepareFreshDirectory(directory: File) {
        directory.deleteRecursively()
        if (!directory.mkdirs() && !directory.isDirectory) throw IOException("could not create $directory")
    }

    /** Runs a write to the app's own storage, turning "no space" into [NoSpaceException]. */
    private inline fun <T> writing(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        if (e !is NotABackupException && isNoSpace(e)) throw NoSpaceException(e) else throw e
    }

    private fun isNoSpace(error: Throwable): Boolean =
        error.message.orEmpty().let { "ENOSPC" in it || "No space" in it || "SQLITE_FULL" in it || "disk is full" in it } ||
            isLowOnSpace()

    /** Only explains a write that already failed; nothing is reserved in advance. */
    @SuppressLint("UsableSpace")
    private fun isLowOnSpace(): Boolean = filesDir.usableSpace < MIN_FREE_BYTES

    private fun appVersionCode(): Long = try {
        PackageInfoCompat.getLongVersionCode(appContext.packageManager.getPackageInfo(appContext.packageName, 0))
    } catch (e: Exception) {
        0L
    }

    private class NoSpaceException(cause: Throwable) : IOException(cause)
    private class NotABackupException(message: String) : IOException(message)
    private class DamagedDatabaseException : IOException("integrity_check failed")

    companion object {
        private const val TAG = "ChotoDokanBackup"

        /** One backup or restore at a time in the process, whichever repository instance runs it. */
        private val dataLock = Mutex()

        const val WORK_DIRECTORY = "backup"
        const val RESTORE_DIRECTORY = "restore"
        const val SAFETY_DIRECTORY = "safety_backup"

        private const val INCOMING_SUFFIX = ".incoming"
        private const val OLD_SUFFIX = ".old"
        private const val WAL_SUFFIX = "-wal"
        private const val SHM_SUFFIX = "-shm"
        private const val JOURNAL_SUFFIX = "-journal"

        /** Every table a restorable database must have (docs/03-database-schema.md). */
        val REQUIRED_TABLES = setOf(
            "products", "customers", "invoices", "invoice_items", "customer_payments", "calculations", "room_master_table",
        )

        private const val BUFFER_BYTES = 64 * 1024
        private const val MAX_ENTRIES = 50_000
        private const val MAX_MANIFEST_BYTES = 64 * 1024
        private const val MAX_DATABASE_BYTES = 1L * 1024 * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
        private const val MAX_TOTAL_BYTES = 4L * 1024 * 1024 * 1024
        private const val MIN_FREE_BYTES = 1L * 1024 * 1024
    }
}
