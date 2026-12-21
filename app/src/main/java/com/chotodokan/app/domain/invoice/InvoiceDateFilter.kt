package com.chotodokan.app.domain.invoice

import com.chotodokan.app.domain.report.DayRange
import java.time.ZoneId

/** Epoch-millisecond range: [fromInclusive, toExclusive). */
data class DateRange(val fromInclusive: Long, val toExclusive: Long)

/**
 * The date filter on the ইনভয়েস list (docs/04-navigation-and-ui.md §4.2, A21): আজ, গতকাল,
 * ৭ দিন, এই মাস, গত মাস, সব or তারিখ বাছুন. Days and months follow the phone's time zone,
 * like invoice numbers.
 */
enum class InvoiceDateFilter {
    TODAY,
    YESTERDAY,

    /** Today and the six days before it. */
    LAST_7_DAYS,
    THIS_MONTH,

    /** The whole month before this one. */
    LAST_MONTH,
    ALL,

    /** The owner's own first and last day. */
    CUSTOM;

    /**
     * The whole days this filter shows at [now], both ends included, or null for [ALL].
     * [custom] is used for [CUSTOM]; without one it is the first of this month to today.
     */
    fun days(now: Long, zone: ZoneId, custom: DayRange? = null): DayRange? {
        val today = DayRange.dayOf(now, zone)
        return when (this) {
            TODAY -> DayRange(today, today)
            YESTERDAY -> today.minusDays(1).let { DayRange(it, it) }
            LAST_7_DAYS -> DayRange(today.minusDays(6), today)
            THIS_MONTH -> DayRange.thisMonth(now, zone)
            LAST_MONTH -> {
                val first = today.withDayOfMonth(1).minusMonths(1)
                DayRange(first, first.plusMonths(1).minusDays(1))
            }
            ALL -> null
            CUSTOM -> custom ?: DayRange.defaultCustom(now, zone)
        }
    }

    /** The range of invoice dates this filter shows at [now], or null for [ALL]. */
    fun range(now: Long, zone: ZoneId, custom: DayRange? = null): DateRange? = days(now, zone, custom)?.millis(zone)
}

