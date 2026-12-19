package com.chotodokan.app.domain.backup

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/** Which automatic Google Drive backup a run makes (ADR-19). */
enum class AutoBackupKind(val driveValue: String) {
    /** Made every night at 12:00 AM. Removed from Drive once a later monthly backup succeeds. */
    DAILY("daily"),

    /** Made on the 1st of every month at 12:00 AM. Kept. */
    MONTHLY("monthly"),
    ;

    companion object {
        fun fromDriveValue(value: String?): AutoBackupKind? = entries.firstOrNull { it.driveValue == value }
    }
}

/** What the plan needs to know about earlier runs. Times are epoch milliseconds. */
data class AutoBackupHistory(
    /** When the owner turned automatic backup on (the first month only gets daily backups). */
    val enabledAt: Long,
    val lastDailyAt: Long? = null,
    val lastMonthlyAt: Long? = null,
    /** The local day of the last failed or started attempt (epoch day), and how many that day. */
    val attemptDay: Long? = null,
    val attemptsThatDay: Int = 0,
)

/** A backup file the app put in its Drive folder. */
data class DriveBackupFile(val id: String, val name: String, val kind: AutoBackupKind?, val createdAt: Long?)

/**
 * The rules of the automatic Drive backup, in plain Kotlin so they can be tested on the JVM.
 *
 * - A run is planned for every local midnight ([nextMidnight]). Android may start it later
 *   (phone off, no internet, battery saving), so a run decides from the history what is still
 *   owed instead of trusting the clock ([kindDue]).
 * - On the first run of a month (normally the 1st at 12:00 AM; later if the phone missed it)
 *   a MONTHLY backup is made instead of the daily one, except in the month auto backup was
 *   turned on, which has no monthly backup yet.
 * - Otherwise one DAILY backup per local day.
 * - After a monthly backup has succeeded, every daily backup made before it is removed
 *   ([dailiesToRemove]); monthly backups are kept.
 * - Failed runs are retried by the hourly check, at most [MAX_ATTEMPTS_PER_DAY] times a day, so
 *   a broken connection does not make a backup file every hour all night.
 */
object AutoBackupPlan {

    const val MAX_ATTEMPTS_PER_DAY = 4

    /** The next local 12:00 AM strictly after [now]. */
    fun nextMidnight(now: Instant, zone: ZoneId): Instant {
        val today = now.atZone(zone).toLocalDate()
        return startOfDay(today.plusDays(1), zone).toInstant()
    }

    /**
     * What to back up now, or null when nothing is owed. [force] is the owner's "এখনই ব্যাকআপ
     * নিন": it always makes a backup (a monthly one if that is owed, else a daily one).
     */
    fun kindDue(now: Instant, zone: ZoneId, history: AutoBackupHistory, force: Boolean = false): AutoBackupKind? {
        if (monthlyDue(now, zone, history)) return AutoBackupKind.MONTHLY
        if (force) return AutoBackupKind.DAILY
        val today = now.atZone(zone).toLocalDate()
        val lastAny = listOfNotNull(history.lastDailyAt, history.lastMonthlyAt).maxOrNull()
        val doneToday = lastAny != null && Instant.ofEpochMilli(lastAny).atZone(zone).toLocalDate() == today
        return if (doneToday) null else AutoBackupKind.DAILY
    }

    fun monthlyDue(now: Instant, zone: ZoneId, history: AutoBackupHistory): Boolean {
        val month = YearMonth.from(now.atZone(zone))
        val monthStart = startOfDay(month.atDay(1), zone).toInstant().toEpochMilli()
        if (history.enabledAt >= monthStart) return false // turned on during this month
        val lastMonthly = history.lastMonthlyAt ?: return true
        return YearMonth.from(Instant.ofEpochMilli(lastMonthly).atZone(zone)) != month
    }

    /** False once today's tries are used up; the owner's own "এখনই" is never held back. */
    fun mayTryNow(now: Instant, zone: ZoneId, history: AutoBackupHistory, force: Boolean = false): Boolean {
        if (force) return true
        val today = now.atZone(zone).toLocalDate().toEpochDay()
        return history.attemptDay != today || history.attemptsThatDay < MAX_ATTEMPTS_PER_DAY
    }

    /** The history after one more attempt at [now]. */
    fun countAttempt(now: Instant, zone: ZoneId, history: AutoBackupHistory): AutoBackupHistory {
        val today = now.atZone(zone).toLocalDate().toEpochDay()
        val count = if (history.attemptDay == today) history.attemptsThatDay + 1 else 1
        return history.copy(attemptDay = today, attemptsThatDay = count)
    }

    /**
     * Daily backups to remove after the monthly backup made at [lastMonthlyAt]: every daily one
     * made before it. A file whose time is unknown is left alone.
     */
    fun dailiesToRemove(files: List<DriveBackupFile>, lastMonthlyAt: Long?): List<DriveBackupFile> {
        if (lastMonthlyAt == null) return emptyList()
        return files.filter { it.kind == AutoBackupKind.DAILY && it.createdAt != null && it.createdAt < lastMonthlyAt }
    }

    /** `choto-dokan-daily-2026-12-20-0000.zip` / `choto-dokan-monthly-2027-01-01-0000.zip`. */
    fun fileName(kind: AutoBackupKind, at: Instant, zone: ZoneId): String {
        val t = at.atZone(zone)
        fun two(v: Int) = v.toString().padStart(2, '0')
        return "choto-dokan-${kind.driveValue}-${t.year}-${two(t.monthValue)}-${two(t.dayOfMonth)}-${two(t.hour)}${two(t.minute)}.zip"
    }

    private fun startOfDay(day: LocalDate, zone: ZoneId): ZonedDateTime =
        ZonedDateTime.of(day, LocalTime.MIDNIGHT, zone) // a DST gap at midnight moves it to the first valid time
}
