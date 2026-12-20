package com.chotodokan.app.domain.report

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The home graph's periods and bars (A20), sales added to the right bar in the phone's zone. */
class SalesChartTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")
    private val today = LocalDate.of(2026, 12, 20) // a Sunday
    private val anyCustom = DayRange(LocalDate.of(2026, 12, 1), today)

    private fun at(day: LocalDate, hour: Int, minute: Int = 0, second: Int = 0, nanos: Int = 0): Long =
        ZonedDateTime.of(day.atTime(hour, minute, second, nanos), dhaka).toInstant().toEpochMilli()

    @Test
    fun periods_coverTheRightDays() {
        assertEquals(DayRange(LocalDate.of(2026, 12, 14), today), SalesChart.days(ChartPeriod.WEEK, today, anyCustom))
        assertEquals(DayRange(LocalDate.of(2026, 12, 1), today), SalesChart.days(ChartPeriod.MONTH, today, anyCustom))
        val custom = DayRange(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 4, 2))
        assertEquals(custom, SalesChart.days(ChartPeriod.CUSTOM, today, custom))
        // On the 1st, this month is just today.
        val first = LocalDate.of(2027, 1, 1)
        assertEquals(DayRange(first, first), SalesChart.days(ChartPeriod.MONTH, first, anyCustom))
    }

    @Test
    fun upTo31Days_getABarADay() {
        val days = DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
        assertEquals(ChartStep.DAY, SalesChart.step(days))
        val bars = SalesChart.emptyBars(days)
        assertEquals(31, bars.size)
        assertEquals(bars.first().start, bars.first().end)
    }

    @Test
    fun longerRanges_getWeeks_thenMonths_coveringEveryDayOnce() {
        val weeks = DayRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 20)) // 81 days
        assertEquals(ChartStep.WEEK, SalesChart.step(weeks))
        val weekBars = SalesChart.emptyBars(weeks)
        assertEquals(12, weekBars.size) // 11 full weeks and 4 days
        assertEquals(LocalDate.of(2026, 10, 7), weekBars.first().end)
        assertEquals(LocalDate.of(2026, 12, 17), weekBars.last().start)
        assertEquals(weeks.end, weekBars.last().end)

        val months = DayRange(LocalDate.of(2026, 1, 15), LocalDate.of(2026, 12, 20))
        assertEquals(ChartStep.MONTH, SalesChart.step(months))
        val monthBars = SalesChart.emptyBars(months)
        assertEquals(12, monthBars.size)
        assertEquals(LocalDate.of(2026, 1, 31), monthBars.first().end)
        assertEquals(LocalDate.of(2026, 2, 1), monthBars[1].start)
        assertEquals(LocalDate.of(2026, 12, 20), monthBars.last().end)

        for (bars in listOf(weekBars, monthBars)) {
            bars.zipWithNext { a, b -> assertEquals(a.end.plusDays(1), b.start) }
        }
    }

    @Test
    fun group_addsEachSaleToItsBar_andLeavesOutTheRest() {
        val days = SalesChart.days(ChartPeriod.WEEK, today, anyCustom)
        val sales = listOf(
            DatedAmount(at(today, 9), 30_000),
            DatedAmount(at(today, 23, 59, 59, 999_000_000), 5_000),
            DatedAmount(at(today.minusDays(2), 0), 8_000),
            DatedAmount(at(today.minusDays(6), 12), 100),
            DatedAmount(at(today.minusDays(7), 12), 500),
            DatedAmount(at(today.plusDays(1), 0), 700),
        )
        val bars = SalesChart.group(sales, days, dhaka)
        assertEquals(listOf(100L, 0L, 0L, 0L, 8_000L, 0L, 35_000L), bars.map { it.salesPaisa })
    }

    @Test
    fun group_intoWeeksAndMonths() {
        val weeks = DayRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 12, 20))
        val sales = listOf(DatedAmount(at(LocalDate.of(2026, 10, 7), 20), 100), DatedAmount(at(LocalDate.of(2026, 10, 8), 8), 200))
        assertEquals(listOf(100L, 200L), SalesChart.group(sales, weeks, dhaka).take(2).map { it.salesPaisa })
        val months = DayRange(LocalDate.of(2026, 1, 15), LocalDate.of(2026, 12, 20))
        val more = listOf(DatedAmount(at(LocalDate.of(2026, 2, 28), 23), 1), DatedAmount(at(LocalDate.of(2026, 2, 1), 0), 2))
        assertEquals(3L, SalesChart.group(more, months, dhaka)[1].salesPaisa)
    }

    @Test
    fun group_usesThePhonesZone_forTheDay() {
        val days = SalesChart.days(ChartPeriod.WEEK, today, anyCustom)
        // 20 December 01:00 in Dhaka is still 19 December in UTC.
        val sale = DatedAmount(at(today, 1), 1_000)
        assertEquals(1_000L, SalesChart.group(listOf(sale), days, dhaka).last().salesPaisa)
        val inUtc = SalesChart.group(listOf(sale), days, ZoneId.of("UTC"))
        assertEquals(0L, inUtc.last().salesPaisa)
        assertEquals(1_000L, inUtc[5].salesPaisa)
    }

    @Test
    fun labels() {
        val day = ChartBar(today, today, 0)
        assertEquals("আজ", SalesChart.barLabel(day, ChartStep.DAY, today))
        assertEquals("১৯", SalesChart.barLabel(ChartBar(today.minusDays(1), today.minusDays(1), 0), ChartStep.DAY, today))
        assertEquals("১৪", SalesChart.barLabel(ChartBar(LocalDate.of(2026, 12, 14), today, 0), ChartStep.WEEK, today))
        assertEquals("ডিসে", SalesChart.barLabel(ChartBar(LocalDate.of(2026, 12, 1), today, 0), ChartStep.MONTH, today))
    }

    @Test
    fun titles_nameTheDaysInBengali() {
        assertEquals("আজ, ২০ ডিসেম্বর", SalesChart.dayTitle(today, today))
        assertEquals("১৯ ডিসেম্বর, শনিবার", SalesChart.dayTitle(today.minusDays(1), today))
        assertEquals("৩১ জানুয়ারি, রবিবার", SalesChart.dayTitle(LocalDate.of(2027, 1, 31), today))
        assertEquals("১৪ – ২০ ডিসেম্বর", SalesChart.rangeTitle(LocalDate.of(2026, 12, 14), today, today))
        assertEquals("২৮ নভেম্বর – ৪ ডিসেম্বর", SalesChart.rangeTitle(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 4), today))
        assertEquals(
            "২৮ ডিসেম্বর ২০২৬ – ৩ জানুয়ারি ২০২৭",
            SalesChart.rangeTitle(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3), today),
        )
        assertEquals("নভেম্বর ২০২৬", SalesChart.rangeTitle(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), today))
    }
}
