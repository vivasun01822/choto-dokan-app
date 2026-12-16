package com.chotodokan.app.domain

/**
 * Converts between ASCII digits (0-9) and Bengali digits (০-৯) (ADR-07).
 * Numbers are stored and computed with ASCII digits and shown with Bengali digits.
 * Every other character is left unchanged.
 */
object BanglaDigits {

    private const val BANGLA_ZERO = '০' // U+09E6

    /** "Tk 1,250.50" -> "Tk ১,২৫০.৫০". */
    fun toBangla(text: String): String = buildString(text.length) {
        for (ch in text) append(if (ch in '0'..'9') BANGLA_ZERO + (ch - '0') else ch)
    }

    /** "১২০" -> "120". ASCII digits stay as they are, so mixed input works too. */
    fun toAscii(text: String): String = buildString(text.length) {
        for (ch in text) append(if (isBanglaDigit(ch)) '0' + (ch - BANGLA_ZERO) else ch)
    }

    fun toBangla(number: Long): String = toBangla(number.toString())

    fun toBangla(number: Int): String = toBangla(number.toString())

    fun isBanglaDigit(ch: Char): Boolean = ch in BANGLA_ZERO..(BANGLA_ZERO + 9)

    /** True for an ASCII or a Bengali digit. */
    fun isAnyDigit(ch: Char): Boolean = ch in '0'..'9' || isBanglaDigit(ch)
}
