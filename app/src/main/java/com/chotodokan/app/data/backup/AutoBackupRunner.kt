package com.chotodokan.app.data.backup

import android.net.Uri
import android.util.Log
import com.chotodokan.app.data.drive.DriveApi
import com.chotodokan.app.data.drive.DriveAuthorizer
import com.chotodokan.app.data.drive.DriveErrorKind
import com.chotodokan.app.data.drive.DriveException
import com.chotodokan.app.data.drive.DriveToken
import com.chotodokan.app.data.local.AutoBackupProblem
import com.chotodokan.app.data.local.AutoBackupStore
import com.chotodokan.app.data.repository.BackupError
import com.chotodokan.app.data.repository.BackupOperations
import com.chotodokan.app.data.repository.BackupResult
import com.chotodokan.app.domain.backup.AutoBackupKind
import com.chotodokan.app.domain.backup.AutoBackupPlan
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

/** What one run of the automatic backup did. */
sealed interface AutoBackupOutcome {
    data class Uploaded(val kind: AutoBackupKind, val removedDailies: Int) : AutoBackupOutcome

    /** Turned off, or no account picked. */
    data object Off : AutoBackupOutcome

    /** Today's backup is already on Drive. */
    data object NothingDue : AutoBackupOutcome

    /** Today's tries are used up; tomorrow's midnight run tries again. */
    data object TriedEnoughToday : AutoBackupOutcome

    /** Another run is going on right now. */
    data object AlreadyRunning : AutoBackupOutcome

    data class Failed(val problem: AutoBackupProblem) : AutoBackupOutcome
}

/**
 * One automatic Google Drive backup (ADR-19, docs/07-backup-restore.md 7.5). Called by the
 * midnight and hourly WorkManager jobs, and by "এখনই Drive-এ ব্যাকআপ নিন".
 *
 * 1. Decide what is owed ([AutoBackupPlan]); stop if nothing is.
 * 2. Get a Drive token silently (asking the owner is only possible on the screen).
 * 3. Make the same zip as a manual backup ([BackupOperations.createBackup]) in the app's cache.
 * 4. Upload it into the "Choto Dokan backups" folder, tagged daily or monthly.
 * 5. After any successful upload, if a monthly backup exists, move every daily backup made before
 *    the latest monthly one to Drive's bin. Doing this after every success (not only right after
 *    the monthly one) means a clean-up that failed is simply done the next night.
 * Every outcome is written to [AutoBackupStore] for the screen. The zip is always deleted.
 */
class AutoBackupRunner(
    private val store: AutoBackupStore,
    private val backups: BackupOperations,
    private val authorizer: DriveAuthorizer,
    private val driveFor: (accessToken: String) -> DriveApi,
    private val workDirectory: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    suspend fun run(force: Boolean = false): AutoBackupOutcome = withContext(ioDispatcher + NonCancellable) {
        if (!running.tryLock()) return@withContext AutoBackupOutcome.AlreadyRunning
        try {
            runLocked(force)
        } finally {
            running.unlock()
        }
    }

    private suspend fun runLocked(force: Boolean): AutoBackupOutcome {
        val settings = store.read()
        val account = settings.accountName
        if (!settings.enabled || account == null) return AutoBackupOutcome.Off

        val now = Instant.ofEpochMilli(clock())
        val zone = zone()
        val history = settings.history
        val kind = AutoBackupPlan.kindDue(now, zone, history, force) ?: return AutoBackupOutcome.NothingDue
        if (!AutoBackupPlan.mayTryNow(now, zone, history, force)) return AutoBackupOutcome.TriedEnoughToday
        store.recordAttempt(AutoBackupPlan.countAttempt(now, zone, history), now.toEpochMilli())

        val file = File(workDirectory, AutoBackupPlan.fileName(kind, now, zone))
        try {
            val token = when (val t = authorizer.tokenSilently(account)) {
                is DriveToken.Ready -> t.accessToken
                DriveToken.NeedsOwner -> return fail(AutoBackupProblem.NEEDS_OWNER)
                DriveToken.NotSetUp -> return fail(AutoBackupProblem.NOT_SET_UP)
                DriveToken.NoPlayServices -> return fail(AutoBackupProblem.NO_PLAY_SERVICES)
                DriveToken.Unreachable -> return fail(AutoBackupProblem.NO_INTERNET)
                is DriveToken.Failed -> return fail(AutoBackupProblem.NEEDS_OWNER)
            }
            val drive = driveFor(token)
            val folderId = drive.backupFolder(settings.folderId)
            if (folderId != settings.folderId) store.setFolderId(folderId)

            if (!workDirectory.isDirectory && !workDirectory.mkdirs()) return fail(AutoBackupProblem.PHONE_STORAGE_FULL)
            when (val made = backups.createBackup(Uri.fromFile(file))) {
                is BackupResult.Failed -> return fail(
                    if (made.error == BackupError.STORAGE_FULL) AutoBackupProblem.PHONE_STORAGE_FULL else AutoBackupProblem.BACKUP_FAILED,
                )
                is BackupResult.Saved -> Unit
            }

            drive.upload(file, file.name, folderId, kind, now.toEpochMilli())
            store.recordSuccess(kind, now.toEpochMilli())
            return AutoBackupOutcome.Uploaded(kind, removeOldDailies(drive, folderId))
        } catch (e: DriveException) {
            Log.w(TAG, "auto backup failed: ${e.kind}", e)
            return fail(
                when (e.kind) {
                    DriveErrorKind.NETWORK -> AutoBackupProblem.NO_INTERNET
                    DriveErrorKind.UNAUTHORIZED -> AutoBackupProblem.NEEDS_OWNER
                    DriveErrorKind.STORAGE_FULL -> AutoBackupProblem.DRIVE_FULL
                    DriveErrorKind.DRIVE_ERROR -> AutoBackupProblem.DRIVE_ERROR
                },
            )
        } catch (e: IOException) {
            Log.w(TAG, "auto backup failed", e)
            return fail(AutoBackupProblem.NO_INTERNET)
        } finally {
            file.delete()
            store.finishRun()
        }
    }

    /** Never fails the run: a backup that reached Drive is a success even if the bin step did not. */
    private fun removeOldDailies(drive: DriveApi, folderId: String): Int {
        val lastMonthly = store.read().lastMonthlyAt ?: return 0
        return try {
            val old = AutoBackupPlan.dailiesToRemove(drive.listBackups(folderId), lastMonthly)
            old.forEach { drive.moveToBin(it.id) }
            old.size
        } catch (e: IOException) {
            Log.w(TAG, "old daily backups not removed; tried again after the next backup", e)
            0
        }
    }

    private fun fail(problem: AutoBackupProblem): AutoBackupOutcome {
        store.recordProblem(problem, clock())
        return AutoBackupOutcome.Failed(problem)
    }

    private companion object {
        const val TAG = "ChotoDokanAutoBackup"

        /** One run at a time in the process (midnight job, hourly check, "এখনই"). */
        val running = Mutex()
    }
}
