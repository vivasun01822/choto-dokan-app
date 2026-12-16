package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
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
}
