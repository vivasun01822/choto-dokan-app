package com.chotodokan.app.domain.share

/**
 * Turns a customer's saved phone number (ASCII digits, [com.chotodokan.app.domain.PhoneNumbers])
 * into the full international number WhatsApp needs, without "+" (ADR-20). Plain Kotlin.
 *
 * Bangladesh mobile numbers are saved the way shops write them, "01711223344", so the country
 * code 880 is added. A number that already starts with 880 is kept. A number written with "00"
 * in front of the country code loses the "00". Any other number of 11 to 15 digits that does not
 * start with 0 is taken to hold its own country code. Anything else (too short, a land line
 * written with its area code) gets null: it can still be texted, but not sent to on WhatsApp.
 */
object WhatsAppNumber {

    private const val BD_COUNTRY = "880"
    private const val BD_MOBILE_LOCAL_LENGTH = 11   // 01XXXXXXXXX
    private const val BD_MOBILE_FULL_LENGTH = 13    // 8801XXXXXXXXX
    private const val MIN_INTERNATIONAL = 11
    private const val MAX_INTERNATIONAL = 15

    fun of(phone: String?): String? {
        if (phone.isNullOrEmpty() || !phone.all { it in '0'..'9' }) return null
        val digits = if (phone.startsWith("00")) phone.drop(2) else phone
        return when {
            digits.length == BD_MOBILE_LOCAL_LENGTH && digits.startsWith("01") -> "88$digits"
            digits.length == BD_MOBILE_LOCAL_LENGTH - 1 && digits.startsWith("1") -> "$BD_COUNTRY$digits"
            digits.startsWith(BD_COUNTRY) ->
                digits.takeIf { it.length == BD_MOBILE_FULL_LENGTH && it[BD_COUNTRY.length] == '1' }
            digits.startsWith("0") -> null
            digits.length in MIN_INTERNATIONAL..MAX_INTERNATIONAL -> digits
            else -> null
        }
    }

    /** The chat id WhatsApp reads from the "jid" extra to open that person's chat. */
    fun jid(internationalNumber: String): String = "$internationalNumber@s.whatsapp.net"
}
