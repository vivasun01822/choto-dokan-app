package com.chotodokan.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Dates and times for display, with Bengali digits (ADR-07). Plain Kotlin.
 * Day/month/year order, as on Bangladeshi receipts: "১৬/১২/২০২৬". Times use the 24-hour
 * clock ("১৫:০৫") so no AM/PM words are needed.
 */
object BanglaDates {

    /** "১৬/১২/২০২৬". */
    fun date(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        day(Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate())

    /** A calendar day, "১৬/১২/২০২৬" (M8 report dates). */
    fun day(day: LocalDate): String =
        BanglaDigits.toBangla("${two(day.dayOfMonth)}/${two(day.monthValue)}/${day.year}")

    /** "১৬/১২/২০২৬, ১৫:০৫". */
    fun dateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val d = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return date(epochMillis, zone) + BanglaDigits.toBangla(", ${two(d.hour)}:${two(d.minute)}")
    }

    private fun two(value: Int) = value.toString().padStart(2, '0')
}
