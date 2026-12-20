package com.chotodokan.app.domain.report

import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.invoice.DateRange
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** One active invoice's date (epoch milliseconds) and its total after discount (paisa), for the home graph. */
data class DatedAmount(val atMillis: Long, val paisa: Long)

/** Sales of one day on the home graph. */
data class DaySales(val day: LocalDate, val salesPaisa: Long)

/**
 * The home screen's graph (A20): sales (total after discount, active invoices, as on রিপোর্ট, A14)
 * of today and the six days before it, one bar a day, oldest first. Days follow the phone's time
 * zone, like the রিপোর্ট screen. Plain Kotlin.
 */
object WeekSales {

    const val DAYS = 7

    /** The seven days that end today, oldest first. */
    fun days(today: LocalDate): List<LocalDate> = (DAYS - 1 downTo 0).map { today.minusDays(it.toLong()) }

    /** From the start of the oldest day to the end of today. */
    fun range(today: LocalDate, zone: ZoneId): DateRange = DayRange(today.minusDays(DAYS - 1L), today).millis(zone)

    /** Adds each invoice to its day; days with no sale are 0. Invoices outside the week are left out. */
    fun group(sales: List<DatedAmount>, today: LocalDate, zone: ZoneId): List<DaySales> {
        val totals = days(today).associateWith { 0L }.toMutableMap()
        for (sale in sales) {
            val day = DayRange.dayOf(sale.atMillis, zone)
            totals[day]?.let { totals[day] = it + sale.paisa }
        }
        return totals.map { (day, paisa) -> DaySales(day, paisa) }
    }

    /** The short label under a bar: "আজ" for today, otherwise the day of the month, "১৯". */
    fun barLabel(day: LocalDate, today: LocalDate): String =
        if (day == today) TODAY else BanglaDigits.toBangla(day.dayOfMonth)

    /** "১৯ ডিসেম্বর, শনিবার"; "আজ, ২০ ডিসেম্বর" for today. */
    fun dayTitle(day: LocalDate, today: LocalDate): String {
        val date = "${BanglaDigits.toBangla(day.dayOfMonth)} ${MONTHS[day.monthValue - 1]}"
        return if (day == today) "$TODAY, $date" else "$date, ${weekday(day.dayOfWeek)}"
    }

    fun weekday(day: DayOfWeek): String = WEEKDAYS.getValue(day)

    const val TODAY = "আজ"

    private val MONTHS = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর",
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
