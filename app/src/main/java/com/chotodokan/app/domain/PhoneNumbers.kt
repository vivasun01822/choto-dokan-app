package com.chotodokan.app.domain

/** Cleans up phone numbers typed by the user. Plain Kotlin. */
object PhoneNumbers {

    private const val MAX_DIGITS = 15 // longest international number (E.164)
    private val SEPARATORS = setOf(' ', '-', '(', ')', '.')

    /**
     * Returns the number as ASCII digits, "" for blank input, or null when the text is not
     * a phone number. Bengali digits, spaces, dashes, brackets and a leading "+" are
     * accepted: "০১৭১১-২২৩৩৪৪" -> "01711223344", "+880 1711" -> "8801711".
     */
    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return ""
        val cleaned = BanglaDigits.toAscii(raw.trim()).removePrefix("+").filterNot { it in SEPARATORS }
        if (cleaned.isEmpty() || cleaned.length > MAX_DIGITS) return null
        return cleaned.takeIf { text -> text.all { it in '0'..'9' } }
    }
}
