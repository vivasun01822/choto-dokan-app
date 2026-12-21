package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.chotodokan.app.domain.report.DayRange
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class InvoiceDateFilterTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")

    private fun millis(text: String, zone: ZoneId = dhaka) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun today_isTheLocalDay() {
        val now = millis("2026-12-16T00:30")
        assertEquals(DateRange(millis("2026-12-16T00:00"), millis("2026-12-17T00:00")), InvoiceDateFilter.TODAY.range(now, dhaka))
    }

    @Test
    fun thisMonth_coversTheWholeLocalMonth_acrossTheYearEnd() {
        val now = millis("2026-12-31T23:59")
        assertEquals(DateRange(millis("2026-12-01T00:00"), millis("2027-01-01T00:00")), InvoiceDateFilter.THIS_MONTH.range(now, dhaka))
    }

    @Test
    fun all_hasNoRange() {
        assertNull(InvoiceDateFilter.ALL.range(0, dhaka))
    }

    @Test
    fun dayFollowsThePhonesZone_notUtc() {
        // 20:00 UTC on 15 Dec is already 16 Dec in Dhaka.
        val now = millis("2026-12-15T20:00", ZoneId.of("UTC"))
        assertEquals(millis("2026-12-16T00:00"), InvoiceDateFilter.TODAY.range(now, dhaka)!!.fromInclusive)
    }

    @Test
    fun yesterday_isTheDayBefore_acrossTheMonthEnd() {
        val now = millis("2027-01-01T09:00")
        assertEquals(DateRange(millis("2026-12-31T00:00"), millis("2027-01-01T00:00")), InvoiceDateFilter.YESTERDAY.range(now, dhaka))
    }

    @Test
    fun lastSevenDays_isTodayAndTheSixDaysBefore() {
        val now = millis("2026-12-21T18:00")
        val days = InvoiceDateFilter.LAST_7_DAYS.days(now, dhaka)!!
        assertEquals(DayRange(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 21)), days)
        assertEquals(DateRange(millis("2026-12-15T00:00"), millis("2026-12-22T00:00")), InvoiceDateFilter.LAST_7_DAYS.range(now, dhaka))
    }

    @Test
    fun lastMonth_isTheWholeMonthBefore_acrossTheYearStart() {
        val now = millis("2027-01-15T12:00")
        assertEquals(DateRange(millis("2026-12-01T00:00"), millis("2027-01-01T00:00")), InvoiceDateFilter.LAST_MONTH.range(now, dhaka))
    }

    @Test
    fun lastMonth_endsOnTheShortMonthsLastDay() {
        val now = millis("2027-03-31T12:00")
        assertEquals(
            DayRange(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)),
            InvoiceDateFilter.LAST_MONTH.days(now, dhaka),
        )
    }

    @Test
    fun custom_usesThePickedDays_bothIncluded() {
        val picked = DayRange(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5))
        assertEquals(
            DateRange(millis("2026-11-03T00:00"), millis("2026-11-06T00:00")),
            InvoiceDateFilter.CUSTOM.range(millis("2026-12-21T10:00"), dhaka, picked),
        )
    }

    @Test
    fun custom_withoutPickedDays_isTheFirstOfTheMonthToToday() {
        val now = millis("2026-12-21T10:00")
        assertEquals(
            DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 21)),
            InvoiceDateFilter.CUSTOM.days(now, dhaka),
        )
    }

    @Test
    fun all_hasNoDays_evenWithPickedDays() {
        val picked = DayRange(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5))
        assertNull(InvoiceDateFilter.ALL.days(0, dhaka, picked))
    }
}
