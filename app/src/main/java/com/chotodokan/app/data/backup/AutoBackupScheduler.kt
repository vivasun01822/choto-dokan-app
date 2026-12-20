package com.chotodokan.app.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.chotodokan.app.ChotoDokanApp
import com.chotodokan.app.domain.backup.AutoBackupPlan
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Puts the automatic Drive backup on Android's job schedule (ADR-19). A fake in screen tests. */
interface AutoBackupScheduler {
    /** Makes sure the midnight job and the hourly check are planned. Safe to call often. */
    fun ensureScheduled()

    /** The owner's "এখনই Drive-এ ব্যাকআপ নিন": one backup as soon as there is internet. */
    fun backupNow()

    /** Removes every planned run (auto backup turned off). */
    fun cancelAll()
}

/**
 * WorkManager plan, because Android allows no exact background timers without a special
 * permission (docs/07-backup-restore.md 7.5):
 * - "midnight": one job set for the next local 12:00 AM. Android runs it then, or as soon after
 *   as it allows (the phone may be asleep, off or offline). It waits for any internet connection.
 * - "hourly": a check every hour, also only with internet. It does a backup only if one is
 *   still owed (a missed midnight, a failure earlier tonight), and plans the next midnight job.
 * Both run the same [AutoBackupRunner], which does nothing when today's backup is already done.
 * WorkManager keeps the plan across restarts of the phone.
 */
class WorkManagerAutoBackupScheduler(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : AutoBackupScheduler {

    private val appContext = context.applicationContext
    private val workManager get() = WorkManager.getInstance(appContext)

    private val needsInternet = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    override fun ensureScheduled() {
        val now = Instant.ofEpochMilli(clock())
        val delay = Duration.between(now, AutoBackupPlan.nextMidnight(now, zone())).toMillis()
        workManager.enqueueUniqueWork(
            MIDNIGHT,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(needsInternet)
                .addTag(TAG)
                .build(),
        )
        workManager.enqueueUniquePeriodicWork(
            HOURLY,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.HOURS)
                .setConstraints(needsInternet)
                .addTag(TAG)
                .build(),
        )
    }

    override fun backupNow() {
        workManager.enqueueUniqueWork(
            NOW,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setConstraints(needsInternet)
                .setInputData(workDataOf(AutoBackupWorker.KEY_FORCE to true))
                .addTag(TAG)
                .build(),
        )
    }

    override fun cancelAll() {
        workManager.cancelAllWorkByTag(TAG)
    }

    private companion object {
        const val TAG = "auto_backup"
        const val MIDNIGHT = "auto_backup_midnight"
        const val HOURLY = "auto_backup_hourly"
        const val NOW = "auto_backup_now"
    }
}

/**
 * Runs [AutoBackupRunner]. Always reports success to WorkManager: a failure is written to the
 * auto backup's own history and tried again by the hourly check, so WorkManager's own retry
 * timing is not needed. Then it makes sure the next midnight job is planned.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as ChotoDokanApp).container
        container.autoBackupRunner.run(force = inputData.getBoolean(KEY_FORCE, false))
        if (container.autoBackupStore.read().enabled) container.autoBackupScheduler.ensureScheduled()
        return Result.success()
    }

    companion object {
        const val KEY_FORCE = "force"
    }
}
