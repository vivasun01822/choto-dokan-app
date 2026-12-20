package com.chotodokan.app.domain.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** The automatic Drive backup's rules (ADR-19), in Dhaka time, the owner's zone. */
class AutoBackupPlanTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")

    private fun at(text: String): Instant = LocalDateTime.parse(text).atZone(dhaka).toInstant()
    private fun ms(text: String): Long = at(text).toEpochMilli()

    @Test
    fun nextMidnight_isTheNextLocal12Am() {
        assertEquals(at("2026-12-20T00:00"), AutoBackupPlan.nextMidnight(at("2026-12-19T18:36"), dhaka))
        assertEquals(at("2026-12-21T00:00"), AutoBackupPlan.nextMidnight(at("2026-12-20T00:00"), dhaka))
        assertEquals(at("2027-01-01T00:00"), AutoBackupPlan.nextMidnight(at("2026-12-31T23:59:59"), dhaka))
        // 12:00 AM in Dhaka is 18:00 UTC the day before.
        assertEquals(Instant.parse("2026-12-19T18:00:00Z"), AutoBackupPlan.nextMidnight(Instant.parse("2026-12-19T12:00:00Z"), dhaka))
    }

    @Test
    fun nextMidnight_skipsADaylightSavingGap() {
        // São Paulo used to start summer time at midnight: 00:00 did not exist that day.
        val zone = ZoneId.of("America/Sao_Paulo")
        val next = AutoBackupPlan.nextMidnight(LocalDateTime.parse("2018-11-03T20:00").atZone(zone).toInstant(), zone)
        assertEquals(LocalDateTime.parse("2018-11-04T01:00"), LocalDateTime.ofInstant(next, zone))
    }

    @Test
    fun firstMonth_getsDailyBackupsOnly() {
        val history = AutoBackupHistory(enabledAt = ms("2026-12-19T18:40"))
        assertEquals(AutoBackupKind.DAILY, AutoBackupPlan.kindDue(at("2026-12-20T00:00"), dhaka, history))
        assertFalse(AutoBackupPlan.monthlyDue(at("2026-12-31T00:00"), dhaka, history))
    }

    @Test
    fun oneDailyBackupPerDay() {
        val history = AutoBackupHistory(enabledAt = ms("2026-12-19T18:40"), lastDailyAt = ms("2026-12-20T00:02"))
        assertNull(AutoBackupPlan.kindDue(at("2026-12-20T01:00"), dhaka, history))
        assertNull(AutoBackupPlan.kindDue(at("2026-12-20T23:59"), dhaka, history))
        assertEquals(AutoBackupKind.DAILY, AutoBackupPlan.kindDue(at("2026-12-21T00:00"), dhaka, history))
    }

    @Test
    fun theFirstOfTheMonth_makesTheMonthlyBackup_notADailyOne() {
        val history = AutoBackupHistory(enabledAt = ms("2026-12-19T18:40"), lastDailyAt = ms("2026-12-31T00:01"))
        assertEquals(AutoBackupKind.MONTHLY, AutoBackupPlan.kindDue(at("2027-01-01T00:00"), dhaka, history))
        val afterMonthly = history.copy(lastMonthlyAt = ms("2027-01-01T00:03"))
        assertNull(AutoBackupPlan.kindDue(at("2027-01-01T05:00"), dhaka, afterMonthly))
        assertEquals(AutoBackupKind.DAILY, AutoBackupPlan.kindDue(at("2027-01-02T00:00"), dhaka, afterMonthly))
    }

    @Test
    fun aMissedFirst_isMadeUpOnTheNextRun() {
        // Phone off from Dec 31 until Jan 3 morning.
        val history = AutoBackupHistory(enabledAt = ms("2026-11-10T10:00"), lastDailyAt = ms("2026-12-31T00:01"), lastMonthlyAt = ms("2026-12-01T00:00"))
        assertEquals(AutoBackupKind.MONTHLY, AutoBackupPlan.kindDue(at("2027-01-03T08:15"), dhaka, history))
    }

    @Test
    fun backupNow_alwaysMakesOne() {
        val history = AutoBackupHistory(enabledAt = ms("2026-12-19T18:40"), lastDailyAt = ms("2026-12-20T00:02"))
        assertEquals(AutoBackupKind.DAILY, AutoBackupPlan.kindDue(at("2026-12-20T09:00"), dhaka, history, force = true))
        val owedMonthly = AutoBackupHistory(enabledAt = ms("2026-11-10T10:00"))
        assertEquals(AutoBackupKind.MONTHLY, AutoBackupPlan.kindDue(at("2026-12-20T09:00"), dhaka, owedMonthly, force = true))
    }

    @Test
    fun failedTries_areLimitedPerDay_butNotForTheOwnersOwnTap() {
        var history = AutoBackupHistory(enabledAt = ms("2026-12-19T18:40"))
        repeat(AutoBackupPlan.MAX_ATTEMPTS_PER_DAY) {
            assertTrue(AutoBackupPlan.mayTryNow(at("2026-12-20T03:00"), dhaka, history))
            history = AutoBackupPlan.countAttempt(at("2026-12-20T03:00"), dhaka, history)
        }
        assertFalse(AutoBackupPlan.mayTryNow(at("2026-12-20T23:00"), dhaka, history))
        assertTrue(AutoBackupPlan.mayTryNow(at("2026-12-20T23:00"), dhaka, history, force = true))
        // A new day starts a new count.
        assertTrue(AutoBackupPlan.mayTryNow(at("2026-12-21T00:00"), dhaka, history))
        assertEquals(1, AutoBackupPlan.countAttempt(at("2026-12-21T00:00"), dhaka, history).attemptsThatDay)
    }

    @Test
    fun afterAMonthlyBackup_onlyOlderDailyBackupsAreRemoved() {
        val monthlyAt = ms("2027-01-01T00:03")
        val files = listOf(
            DriveBackupFile("d1", "a", AutoBackupKind.DAILY, ms("2026-12-20T00:00")),
            DriveBackupFile("d2", "b", AutoBackupKind.DAILY, ms("2026-12-31T00:01")),
            DriveBackupFile("m0", "c", AutoBackupKind.MONTHLY, ms("2026-12-01T00:00")),
            DriveBackupFile("m1", "d", AutoBackupKind.MONTHLY, monthlyAt),
            DriveBackupFile("d3", "e", AutoBackupKind.DAILY, ms("2027-01-02T00:00")),
            DriveBackupFile("x", "f", null, ms("2026-12-02T00:00")),
            DriveBackupFile("d4", "g", AutoBackupKind.DAILY, null),
        )
        assertEquals(listOf("d1", "d2"), AutoBackupPlan.dailiesToRemove(files, monthlyAt).map { it.id })
        assertTrue(AutoBackupPlan.dailiesToRemove(files, null).isEmpty())
    }

    @Test
    fun fileNames_sayTheKindAndTheLocalTime() {
        assertEquals("choto-dokan-daily-2026-12-20-0000.zip", AutoBackupPlan.fileName(AutoBackupKind.DAILY, at("2026-12-20T00:00"), dhaka))
        assertEquals("choto-dokan-monthly-2027-01-01-0007.zip", AutoBackupPlan.fileName(AutoBackupKind.MONTHLY, at("2027-01-01T00:07"), dhaka))
        assertEquals(AutoBackupKind.MONTHLY, AutoBackupKind.fromDriveValue("monthly"))
        assertNull(AutoBackupKind.fromDriveValue("weekly"))
    }
}
