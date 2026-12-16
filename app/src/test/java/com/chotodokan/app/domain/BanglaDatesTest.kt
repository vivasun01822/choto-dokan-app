package com.chotodokan.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class BanglaDatesTest {

    private val dhaka = ZoneId.of("Asia/Dhaka")

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int, zone: ZoneId) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun date_usesDayMonthYear_withBengaliDigits() {
        assertEquals("০৫/০১/২০২৭", BanglaDates.date(millis(2027, 1, 5, 9, 0, dhaka), dhaka))
    }

    @Test
    fun dateTime_uses24HourClock() {
        assertEquals("১৬/১২/২০২৬, ১৫:০৫", BanglaDates.dateTime(millis(2026, 12, 16, 15, 5, dhaka), dhaka))
    }

    @Test
    fun date_followsTheGivenZone() {
        // 20:00 UTC on 31 December is already 1 January in Dhaka (UTC+6).
        val m = millis(2026, 12, 31, 20, 0, ZoneOffset.UTC)
        assertEquals("৩১/১২/২০২৬", BanglaDates.date(m, ZoneOffset.UTC))
        assertEquals("০১/০১/২০২৭", BanglaDates.date(m, dhaka))
    }
}
