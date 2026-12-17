package com.chotodokan.app.domain.report

import com.chotodokan.app.domain.invoice.DateRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The রিপোর্ট periods (M8): whole days in the phone's time zone, both ends included. */
class ReportPeriodTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")

    private fun millis(zone: ZoneId, y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun today_isTheLocalDay() {
        // 00:30 in Dhaka on 17 December is still 16 December in UTC.
        val now = millis(dhaka, 2026, 12, 17, 0, 30)
        val today = DayRange.today(now, dhaka)
        assertEquals(LocalDate.of(2026, 12, 17), today.start)
        assertTrue(today.isSingleDay)
        assertEquals(DateRange(millis(dhaka, 2026, 12, 17), millis(dhaka, 2026, 12, 18)), today.millis(dhaka))
    }

    @Test
    fun thisMonth_isTheWholeMonth_alsoInFebruaryAndAtTheYearEnd() {
        val dec = DayRange.thisMonth(millis(dhaka, 2026, 12, 31, 23, 59), dhaka)
        assertEquals(DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), dec)
        assertEquals(DateRange(millis(dhaka, 2026, 12, 1), millis(dhaka, 2027, 1, 1)), dec.millis(dhaka))
        assertEquals(LocalDate.of(2028, 2, 29), DayRange.thisMonth(millis(dhaka, 2028, 2, 10), dhaka).end)
        assertEquals(LocalDate.of(2027, 2, 28), DayRange.thisMonth(millis(dhaka, 2027, 2, 1), dhaka).end)
        assertFalse(dec.isSingleDay)
    }

    @Test
    fun defaultCustom_isFirstOfThisMonthToToday() {
        val range = DayRange.defaultCustom(millis(dhaka, 2026, 12, 17, 15), dhaka)
        assertEquals(DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 17)), range)
        // On the 1st it is just that day.
        assertTrue(DayRange.defaultCustom(millis(dhaka, 2026, 12, 1, 8), dhaka).isSingleDay)
    }

    @Test
    fun custom_includesBothEndDays() {
        val range = DayRange(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 2))
        assertEquals(DateRange(millis(dhaka, 2026, 11, 28), millis(dhaka, 2026, 12, 3)), range.millis(dhaka))
    }

    @Test
    fun pickingAStartAfterTheEnd_movesTheEnd_andAnEndBeforeTheStart_movesTheStart() {
        val range = DayRange(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 10))
        assertEquals(DayRange(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 10)), range.withStart(LocalDate.of(2026, 12, 7)))
        assertEquals(DayRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 15)), range.withStart(LocalDate.of(2026, 12, 15)))
        assertEquals(DayRange(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 6)), range.withEnd(LocalDate.of(2026, 12, 6)))
        assertEquals(DayRange(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 30)), range.withEnd(LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun aStartAfterTheEnd_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            DayRange(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1))
        }
    }

    @Test
    fun daysFollowTheTimeZone_includingADaylightSavingChange() {
        // New York moves its clocks forward on 8 March 2026: that day has 23 hours.
        val newYork = ZoneId.of("America/New_York")
        val day = DayRange(LocalDate.of(2026, 3, 8), LocalDate.of(2026, 3, 8)).millis(newYork)
        assertEquals(23L * 60 * 60 * 1000, day.toExclusive - day.fromInclusive)
        // The same instant is a different day in Dhaka and in UTC.
        val instant = millis(dhaka, 2026, 12, 17, 3)
        assertEquals(LocalDate.of(2026, 12, 17), DayRange.dayOf(instant, dhaka))
        assertEquals(LocalDate.of(2026, 12, 16), DayRange.dayOf(instant, ZoneId.of("UTC")))
    }
}
