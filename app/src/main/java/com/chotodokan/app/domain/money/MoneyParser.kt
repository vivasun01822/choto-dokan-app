package com.chotodokan.app.domain.money

import com.chotodokan.app.domain.BanglaDigits

/** Why an amount typed by the user could not be read. */
enum class MoneyParseError {
    /** Nothing typed. */
    EMPTY,

    /** Letters, a minus sign, more than one decimal point or no digits at all. */
    INVALID,

    /** More than two digits after the decimal point (paisa). */
    TOO_MANY_DECIMALS,

    /** Above [MoneyParser.MAX_PAISA]. */
    TOO_LARGE,
}

sealed interface MoneyParseResult {
    data class Success(val paisa: Long) : MoneyParseResult
    data class Failure(val error: MoneyParseError) : MoneyParseResult
}

/**
 * Reads an amount typed by the user into paisa (ADR-06, risk R11). Plain Kotlin.
 *
 * Accepts Bengali and ASCII digits (also mixed), one decimal point with up to two digits,
 * grouping commas, spaces, a leading "৳" and a trailing "টাকা" or "Tk". Negative amounts
 * are rejected: no money field in the app takes a negative value.
 *
 * Commas are treated only as grouping separators and are removed ("১,২৫০" = 1250 taka).
 */
object MoneyParser {

    /** Largest accepted amount: ৯৯,৯৯,৯৯,৯৯৯.৯৯ taka (just under 1,000 crore). */
    const val MAX_PAISA: Long = 99_999_999_999L

    private val SUFFIXES = listOf("টাকা", "tk", "taka")

    fun parse(input: String): MoneyParseResult {
        var text = BanglaDigits.toAscii(input).trim().lowercase()
        if (text.isEmpty()) return failure(MoneyParseError.EMPTY)

        text = text.removePrefix(MoneyFormatter.TAKA_SIGN).trim()
        for (suffix in SUFFIXES) {
            if (text.endsWith(suffix)) {
                text = text.removeSuffix(suffix).trim()
                break
            }
        }
        text = text.filterNot { it == ',' || it.isWhitespace() }
        if (text.isEmpty()) return failure(MoneyParseError.INVALID)

        val parts = text.split('.')
        if (parts.size > 2) return failure(MoneyParseError.INVALID)
        val whole = parts[0]
        val fraction = parts.getOrElse(1) { "" }
        if (whole.isEmpty() && fraction.isEmpty()) return failure(MoneyParseError.INVALID)
        if (!whole.all { it in '0'..'9' } || !fraction.all { it in '0'..'9' }) {
            return failure(MoneyParseError.INVALID)
        }
        if (fraction.length > 2) return failure(MoneyParseError.TOO_MANY_DECIMALS)

        // Compare digit counts first so very long input cannot overflow a Long.
        val wholeDigits = whole.trimStart('0')
        val maxWholeDigits = (MAX_PAISA / MoneyFormatter.PAISA_PER_TAKA).toString().length
        if (wholeDigits.length > maxWholeDigits) return failure(MoneyParseError.TOO_LARGE)

        val taka = if (wholeDigits.isEmpty()) 0L else wholeDigits.toLong()
        val paisa = if (fraction.isEmpty()) 0L else fraction.padEnd(2, '0').toLong()
        val total = taka * MoneyFormatter.PAISA_PER_TAKA + paisa
        if (total > MAX_PAISA) return failure(MoneyParseError.TOO_LARGE)
        return MoneyParseResult.Success(total)
    }

    private fun failure(error: MoneyParseError) = MoneyParseResult.Failure(error)
}
