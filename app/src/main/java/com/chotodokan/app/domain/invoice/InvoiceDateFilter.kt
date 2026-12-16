package com.chotodokan.app.domain.invoice

import java.time.Instant
import java.time.ZoneId

/** Epoch-millisecond range: [fromInclusive, toExclusive). */
data class DateRange(val fromInclusive: Long, val toExclusive: Long)

/**
 * The date filter on the ইনভয়েস list (docs/04-navigation-and-ui.md §4.2): আজ, এই মাস or সব.
 * Days and months follow the phone's time zone, like invoice numbers.
 */
enum class InvoiceDateFilter {
    TODAY,
    THIS_MONTH,
    ALL;

    /** The range of invoice dates this filter shows at [now], or null for [ALL]. */
    fun range(now: Long, zone: ZoneId): DateRange? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (this) {
            TODAY -> DateRange(today.startMillis(zone), today.plusDays(1).startMillis(zone))
            THIS_MONTH -> {
                val first = today.withDayOfMonth(1)
                DateRange(first.startMillis(zone), first.plusMonths(1).startMillis(zone))
            }
            ALL -> null
        }
    }

    private fun java.time.LocalDate.startMillis(zone: ZoneId): Long = atStartOfDay(zone).toInstant().toEpochMilli()
}
