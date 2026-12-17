package com.chotodokan.app.domain.report

import com.chotodokan.app.domain.invoice.DateRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * The period chips on the রিপোর্ট screen (Milestone 8): আজ, এই মাস or তারিখ বাছুন.
 * Days follow the phone's time zone, like the invoice list and invoice numbers.
 */
enum class ReportPeriod { TODAY, THIS_MONTH, CUSTOM }

/**
 * A chosen range of whole days, [start] to [end], both included (A14). [start] is never after
 * [end]: [withStart] and [withEnd] move the other day along when a pick would cross it.
 */
data class DayRange(val start: LocalDate, val end: LocalDate) {

    init {
        require(!start.isAfter(end)) { "start $start is after end $end" }
    }

    /** A new start day; when it is after the end day, the end day moves to it. */
    fun withStart(day: LocalDate): DayRange = DayRange(day, if (day.isAfter(end)) day else end)

    /** A new end day; when it is before the start day, the start day moves to it. */
    fun withEnd(day: LocalDate): DayRange = DayRange(if (day.isBefore(start)) day else start, day)

    /** Epoch-millisecond range from the start of [start] to the start of the day after [end]. */
    fun millis(zone: ZoneId): DateRange =
        DateRange(start.atStartOfDay(zone).toInstant().toEpochMilli(), end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())

    val isSingleDay: Boolean get() = start == end

    companion object {
        /** The day [epochMillis] falls on in [zone]. */
        fun dayOf(epochMillis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

        /** আজ: just today. */
        fun today(now: Long, zone: ZoneId): DayRange = dayOf(now, zone).let { DayRange(it, it) }

        /** এই মাস: the first of this month to the last day of the month. */
        fun thisMonth(now: Long, zone: ZoneId): DayRange {
            val first = dayOf(now, zone).withDayOfMonth(1)
            return DayRange(first, first.plusMonths(1).minusDays(1))
        }

        /** What তারিখ বাছুন starts with the first time: the first of this month to today. */
        fun defaultCustom(now: Long, zone: ZoneId): DayRange {
            val today = dayOf(now, zone)
            return DayRange(today.withDayOfMonth(1), today)
        }
    }
}
