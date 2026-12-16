package com.chotodokan.app.domain.money

import com.chotodokan.app.domain.BanglaDigits

/**
 * Formats paisa amounts for display (ADR-06, ADR-07). Plain Kotlin, no Android imports.
 *
 * - Bengali digits and South Asian grouping: 12345650 paisa -> "৳১,২৩,৪৫৬.৫০".
 * - Whole taka amounts drop the paisa part: 125000 -> "৳১,২৫০".
 * - Negative amounts get a leading minus: -5000 -> "-৳৫০".
 */
object MoneyFormatter {

    const val TAKA_SIGN = "৳"
    const val PAISA_PER_TAKA = 100L

    /** Display text, for example "৳১,২৩,৪৫৬.৫০". */
    fun format(paisa: Long, withSymbol: Boolean = true): String {
        val (negative, taka, paisaPart) = split(paisa)
        val text = buildString {
            if (negative) append('-')
            if (withSymbol) append(TAKA_SIGN)
            append(groupSouthAsian(taka))
            if (paisaPart != 0) append('.').append(paisaPart.toString().padStart(2, '0'))
        }
        return BanglaDigits.toBangla(text)
    }

    /**
     * Text to pre-fill an amount input field: Bengali digits, no grouping, no symbol,
     * for example 12050 -> "১২০.৫০" and 12000 -> "১২০". [MoneyParser] reads it back.
     */
    fun formatForInput(paisa: Long): String {
        val (negative, taka, paisaPart) = split(paisa)
        val text = buildString {
            if (negative) append('-')
            append(taka)
            if (paisaPart != 0) append('.').append(paisaPart.toString().padStart(2, '0'))
        }
        return BanglaDigits.toBangla(text)
    }

    /**
     * Groups an ASCII digit string the South Asian way: the last three digits, then
     * groups of two ("123456789" -> "12,34,56,789").
     */
    internal fun groupSouthAsian(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.substring(0, digits.length - 3)
        val tail = digits.substring(digits.length - 3)
        val groups = ArrayList<String>()
        var end = head.length
        while (end > 0) {
            val start = maxOf(0, end - 2)
            groups.add(0, head.substring(start, end))
            end = start
        }
        return groups.joinToString(",") + "," + tail
    }

    /**
     * Splits into sign, whole taka (ASCII digits) and paisa (0-99). Works on the decimal
     * text so that Long.MIN_VALUE, whose absolute value does not fit in a Long, is safe.
     */
    private fun split(paisa: Long): Triple<Boolean, String, Int> {
        val negative = paisa < 0
        val digits = paisa.toString().removePrefix("-").padStart(3, '0')
        val taka = digits.substring(0, digits.length - 2).trimStart('0').ifEmpty { "0" }
        val paisaPart = digits.substring(digits.length - 2).toInt()
        return Triple(negative, taka, paisaPart)
    }
}
