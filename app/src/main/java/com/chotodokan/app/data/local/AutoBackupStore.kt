package com.chotodokan.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.chotodokan.app.domain.backup.AutoBackupHistory
import com.chotodokan.app.domain.backup.AutoBackupKind
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** Why the last automatic Drive backup did not happen. */
enum class AutoBackupProblem {
    /** Google wants the owner to allow Drive access again (tap the account button). */
    NEEDS_OWNER,

    /** The Google sign-in for this app is not set up yet (docs/09-google-drive-setup.md). */
    NOT_SET_UP,

    /** The phone has no working Google Play services. */
    NO_PLAY_SERVICES,

    /** No internet, or Google did not answer; tried again later. */
    NO_INTERNET,

    /** The owner's Google storage is full. */
    DRIVE_FULL,

    /** Drive said no for another reason; tried again later. */
    DRIVE_ERROR,

    /** No room on the phone to make the backup file first. */
    PHONE_STORAGE_FULL,

    /** The backup file could not be made (for example the app's data failed its check). */
    BACKUP_FAILED,
}

/** Everything the automatic Drive backup remembers. Times are epoch milliseconds. */
data class AutoBackupSettings(
    val enabled: Boolean = false,
    val accountName: String? = null,
    val enabledAt: Long = 0L,
    val lastDailyAt: Long? = null,
    val lastMonthlyAt: Long? = null,
    val attemptDay: Long? = null,
    val attemptsThatDay: Int = 0,
    val folderId: String? = null,
    val problem: AutoBackupProblem? = null,
    val problemAt: Long? = null,
    val runningSince: Long? = null,
) {
    val history: AutoBackupHistory
        get() = AutoBackupHistory(enabledAt, lastDailyAt, lastMonthlyAt, attemptDay, attemptsThatDay)
}

/**
 * The auto backup's settings and history, in their own SharedPreferences file (ADR-13, ADR-19).
 * They are kept apart from [SettingsStore] on purpose: they belong to this phone (its Google
 * account), so they are not in the backup zip and a restore does not change them.
 * Writes use `commit()`; call them off the main thread.
 */
class AutoBackupStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun read(): AutoBackupSettings = AutoBackupSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        accountName = prefs.getString(KEY_ACCOUNT, null),
        enabledAt = prefs.getLong(KEY_ENABLED_AT, 0L),
        lastDailyAt = prefs.long(KEY_LAST_DAILY),
        lastMonthlyAt = prefs.long(KEY_LAST_MONTHLY),
        attemptDay = if (prefs.contains(KEY_ATTEMPT_DAY)) prefs.getLong(KEY_ATTEMPT_DAY, 0L) else null,
        attemptsThatDay = prefs.getInt(KEY_ATTEMPTS, 0),
        folderId = prefs.getString(KEY_FOLDER, null),
        problem = AutoBackupProblem.entries.firstOrNull { it.name == prefs.getString(KEY_PROBLEM, null) },
        problemAt = prefs.long(KEY_PROBLEM_AT),
        runningSince = prefs.long(KEY_RUNNING_SINCE),
    )

    /** The current settings, then again after every change. */
    fun changes(): Flow<AutoBackupSettings> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(read()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(read())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate()

    /**
     * Turns automatic backup on for [accountName]. A different account starts a new history
     * (its Drive has none of the old backups) and a new folder.
     */
    fun turnOn(accountName: String, now: Long): Boolean {
        val current = read()
        val sameAccount = current.accountName == accountName
        return prefs.edit().apply {
            putBoolean(KEY_ENABLED, true)
            putString(KEY_ACCOUNT, accountName)
            if (!current.enabled || !sameAccount) putLong(KEY_ENABLED_AT, now)
            if (!sameAccount) {
                remove(KEY_LAST_DAILY)
                remove(KEY_LAST_MONTHLY)
                remove(KEY_FOLDER)
            }
            remove(KEY_PROBLEM)
            remove(KEY_PROBLEM_AT)
            remove(KEY_ATTEMPT_DAY)
            remove(KEY_ATTEMPTS)
        }.commit()
    }

    /** Stops the automatic backup. The account is remembered, so turning it on again is one tap. */
    fun turnOff(): Boolean = prefs.edit().putBoolean(KEY_ENABLED, false).remove(KEY_RUNNING_SINCE).commit()

    fun setFolderId(id: String?): Boolean = prefs.edit().putString(KEY_FOLDER, id).commit()

    fun recordAttempt(history: AutoBackupHistory, now: Long): Boolean = prefs.edit()
        .putLong(KEY_ATTEMPT_DAY, history.attemptDay ?: 0L)
        .putInt(KEY_ATTEMPTS, history.attemptsThatDay)
        .putLong(KEY_RUNNING_SINCE, now)
        .commit()

    fun recordSuccess(kind: AutoBackupKind, at: Long): Boolean = prefs.edit()
        .putLong(if (kind == AutoBackupKind.MONTHLY) KEY_LAST_MONTHLY else KEY_LAST_DAILY, at)
        .remove(KEY_PROBLEM)
        .remove(KEY_PROBLEM_AT)
        .remove(KEY_ATTEMPT_DAY)
        .remove(KEY_ATTEMPTS)
        .commit()

    fun recordProblem(problem: AutoBackupProblem, at: Long): Boolean = prefs.edit()
        .putString(KEY_PROBLEM, problem.name)
        .putLong(KEY_PROBLEM_AT, at)
        .commit()

    fun finishRun(): Boolean = prefs.edit().remove(KEY_RUNNING_SINCE).commit()

    private fun SharedPreferences.long(key: String): Long? = getLong(key, 0L).takeIf { it > 0 }

    private companion object {
        const val PREFS_NAME = "choto_dokan_auto_backup"
        const val KEY_ENABLED = "enabled"
        const val KEY_ACCOUNT = "account_name"
        const val KEY_ENABLED_AT = "enabled_at"
        const val KEY_LAST_DAILY = "last_daily_at"
        const val KEY_LAST_MONTHLY = "last_monthly_at"
        const val KEY_ATTEMPT_DAY = "attempt_day"
        const val KEY_ATTEMPTS = "attempts_that_day"
        const val KEY_FOLDER = "drive_folder_id"
        const val KEY_PROBLEM = "problem"
        const val KEY_PROBLEM_AT = "problem_at"
        const val KEY_RUNNING_SINCE = "running_since"
    }
}
