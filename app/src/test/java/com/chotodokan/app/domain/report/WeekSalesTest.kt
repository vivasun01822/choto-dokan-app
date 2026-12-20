package com.chotodokan.app.domain.report

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The home graph's days (A20): seven days ending today, sales added to the right day in the phone's zone. */
class WeekSalesTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val today = LocalDate.of(2026, 12, 20) // a Sunday

    private fun at(day: LocalDate, hour: Int, minute: Int = 0, second: Int = 0, nanos: Int = 0): Long =
        ZonedDateTime.of(day.atTime(hour, minute, second, nanos), dhaka).toInstant().toEpochMilli()

    @Test
    fun days_areTheSixDaysBeforeTodayAndToday_oldestFirst() {
        val days = WeekSales.days(today)
        assertEquals(7, days.size)
        assertEquals(LocalDate.of(2026, 12, 14), days.first())
        assertEquals(today, days.last())
    }

    @Test
    fun range_runsFromTheStartOfTheOldestDayToTheEndOfToday() {
        val range = WeekSales.range(today, dhaka)
        assertEquals(at(LocalDate.of(2026, 12, 14), 0), range.fromInclusive)
        assertEquals(at(today.plusDays(1), 0), range.toExclusive)
    }

    @Test
    fun group_addsEachSaleToItsDay_andLeavesEmptyDaysAtZero() {
        val sales = listOf(
            DatedAmount(at(today, 9), 30_000),
            DatedAmount(at(today, 23, 59, 59, 999_000_000), 5_000),
            DatedAmount(at(today.minusDays(2), 0), 8_000),
            DatedAmount(at(today.minusDays(6), 12), 100),
        )
        val week = WeekSales.group(sales, today, dhaka)
        assertEquals(listOf(100L, 0L, 0L, 0L, 8_000L, 0L, 35_000L), week.map { it.salesPaisa })
        assertEquals(WeekSales.days(today), week.map { it.day })
    }

    @Test
    fun group_usesThePhonesZone_forTheDay() {
        // 20 December 01:00 in Dhaka is still 19 December in UTC.
        val sale = DatedAmount(at(today, 1), 1_000)
        assertEquals(1_000L, WeekSales.group(listOf(sale), today, dhaka).last().salesPaisa)
        val utc = ZoneId.of("UTC")
        val inUtc = WeekSales.group(listOf(sale), today, utc)
        assertEquals(0L, inUtc.last().salesPaisa)
        assertEquals(1_000L, inUtc[5].salesPaisa)
    }

    @Test
    fun group_leavesOutSalesOutsideTheWeek() {
        val sales = listOf(DatedAmount(at(today.minusDays(7), 12), 500), DatedAmount(at(today.plusDays(1), 0), 700))
        assertEquals(0L, WeekSales.group(sales, today, dhaka).sumOf { it.salesPaisa })
    }

    @Test
    fun labels_sayAajForToday_andTheDayOfTheMonthOtherwise() {
        assertEquals("আজ", WeekSales.barLabel(today, today))
        assertEquals("১৯", WeekSales.barLabel(today.minusDays(1), today))
        assertEquals("৫", WeekSales.barLabel(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 6)))
    }

    @Test
    fun titles_nameTheDateAndWeekday() {
        assertEquals("আজ, ২০ ডিসেম্বর", WeekSales.dayTitle(today, today))
        assertEquals("১৯ ডিসেম্বর, শনিবার", WeekSales.dayTitle(today.minusDays(1), today))
        assertEquals("১৪ ডিসেম্বর, সোমবার", WeekSales.dayTitle(today.minusDays(6), today))
        assertEquals("৩১ জানুয়ারি, রবিবার", WeekSales.dayTitle(LocalDate.of(2027, 1, 31), today))
    }
}
