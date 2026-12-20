package com.chotodokan.app.domain.report

import com.chotodokan.app.domain.BanglaDigits
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** One active invoice's date (epoch milliseconds) and its total after discount (paisa), for the home graph. */
data class DatedAmount(val atMillis: Long, val paisa: Long)

/** The periods on the home graph (A20): the last 7 days, this month so far, or picked dates. */
enum class ChartPeriod { WEEK, MONTH, CUSTOM }

/** What one bar stands for. Short periods get a bar a day; long ones a bar a week or a month. */
enum class ChartStep { DAY, WEEK, MONTH }

/** One bar: the days it covers ([start] to [end], both included) and their sales. */
data class ChartBar(val start: LocalDate, val end: LocalDate, val salesPaisa: Long)

/**
 * The home screen's sales graph (A20): sales (total after discount, active invoices, as on রিপোর্ট,
 * A14) of a period, split into bars. Up to [MAX_DAY_BARS] days get a bar a day; up to
 * [MAX_WEEK_BARS] weeks a bar per 7 days, counted from the first day; anything longer a bar per
 * calendar month. Days follow the phone's time zone, like the রিপোর্ট screen. Plain Kotlin.
 */
object SalesChart {

    const val WEEK_DAYS = 7
    const val MAX_DAY_BARS = 31
    const val MAX_WEEK_BARS = 26

    /** The days a period covers: today and the 6 days before; the 1st of this month to today; or [custom]. */
    fun days(period: ChartPeriod, today: LocalDate, custom: DayRange): DayRange = when (period) {
        ChartPeriod.WEEK -> DayRange(today.minusDays(WEEK_DAYS - 1L), today)
        ChartPeriod.MONTH -> DayRange(today.withDayOfMonth(1), today)
        ChartPeriod.CUSTOM -> custom
    }

    fun dayCount(days: DayRange): Long = ChronoUnit.DAYS.between(days.start, days.end) + 1

    fun step(days: DayRange): ChartStep = when {
        dayCount(days) <= MAX_DAY_BARS -> ChartStep.DAY
        dayCount(days) <= MAX_WEEK_BARS * WEEK_DAYS.toLong() -> ChartStep.WEEK
        else -> ChartStep.MONTH
    }

    /** The bars of [days], oldest first, all at 0. Together they cover every day exactly once. */
    fun emptyBars(days: DayRange): List<ChartBar> {
        val bars = mutableListOf<ChartBar>()
        var start = days.start
        val step = step(days)
        while (!start.isAfter(days.end)) {
            val natural = when (step) {
                ChartStep.DAY -> start
                ChartStep.WEEK -> start.plusDays(WEEK_DAYS - 1L)
                ChartStep.MONTH -> YearMonth.from(start).atEndOfMonth()
            }
            val end = if (natural.isAfter(days.end)) days.end else natural
            bars += ChartBar(start, end, 0)
            start = end.plusDays(1)
        }
        return bars
    }

    /** Adds each invoice to its bar. Invoices outside [days] are left out. */
    fun group(sales: List<DatedAmount>, days: DayRange, zone: ZoneId): List<ChartBar> {
        val bars = emptyBars(days)
        val totals = LongArray(bars.size)
        for (sale in sales) {
            val day = DayRange.dayOf(sale.atMillis, zone)
            if (day.isBefore(days.start) || day.isAfter(days.end)) continue
            val index = bars.binarySearch { bar -> if (bar.end.isBefore(day)) -1 else if (bar.start.isAfter(day)) 1 else 0 }
            if (index >= 0) totals[index] += sale.paisa
        }
        return bars.mapIndexed { i, bar -> bar.copy(salesPaisa = totals[i]) }
    }

    /**
     * The short label under a bar: "আজ" for today, otherwise the first day's day of the month
     * ("১৯"); a month's bar has the month's short name ("ডিসে").
     */
    fun barLabel(bar: ChartBar, step: ChartStep, today: LocalDate): String = when {
        step == ChartStep.MONTH -> SHORT_MONTHS[bar.start.monthValue - 1]
        step == ChartStep.DAY && bar.start == today -> TODAY
        else -> BanglaDigits.toBangla(bar.start.dayOfMonth)
    }

    /** What a picked bar covers: "আজ, ২০ ডিসেম্বর", "১৪ – ২০ ডিসেম্বর" or "ডিসেম্বর ২০২৬". */
    fun barTitle(bar: ChartBar, today: LocalDate): String = rangeTitle(bar.start, bar.end, today)

    /** A day, "১৯ ডিসেম্বর, শনিবার" ("আজ, ২০ ডিসেম্বর" for today); or a range of days. */
    fun rangeTitle(start: LocalDate, end: LocalDate, today: LocalDate): String {
        if (start == end) return dayTitle(start, today)
        if (start.dayOfMonth == 1 && end == YearMonth.from(start).atEndOfMonth()) {
            return "${month(start)} ${BanglaDigits.toBangla(start.year)}"
        }
        val sameYear = start.year == end.year
        val from = when {
            !sameYear -> "${dayMonth(start)} ${BanglaDigits.toBangla(start.year)}"
            start.month == end.month -> BanglaDigits.toBangla(start.dayOfMonth)
            else -> dayMonth(start)
        }
        val to = if (sameYear) dayMonth(end) else "${dayMonth(end)} ${BanglaDigits.toBangla(end.year)}"
        return "$from – $to"
    }

    /** "১৯ ডিসেম্বর, শনিবার"; "আজ, ২০ ডিসেম্বর" for today. */
    fun dayTitle(day: LocalDate, today: LocalDate): String =
        if (day == today) "$TODAY, ${dayMonth(day)}" else "${dayMonth(day)}, ${weekday(day.dayOfWeek)}"

    fun weekday(day: DayOfWeek): String = WEEKDAYS.getValue(day)

    private fun dayMonth(day: LocalDate) = "${BanglaDigits.toBangla(day.dayOfMonth)} ${month(day)}"

    private fun month(day: LocalDate) = MONTHS[day.monthValue - 1]

    const val TODAY = "আজ"

    private val MONTHS = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর",
    )

    private val SHORT_MONTHS = listOf(
        "জানু", "ফেব্রু", "মার্চ", "এপ্রি", "মে", "জুন",
        "জুলা", "আগ", "সেপ্টে", "অক্টো", "নভে", "ডিসে",
    )

    private val WEEKDAYS = mapOf(
        DayOfWeek.SATURDAY to "শনিবার",
        DayOfWeek.SUNDAY to "রবিবার",
        DayOfWeek.MONDAY to "সোমবার",
        DayOfWeek.TUESDAY to "মঙ্গলবার",
        DayOfWeek.WEDNESDAY to "বুধবার",
        DayOfWeek.THURSDAY to "বৃহস্পতিবার",
        DayOfWeek.FRIDAY to "শুক্রবার",
    )
}
