package com.chotodokan.app.domain.money

import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyParserTest {

    private fun ok(input: String, paisa: Long) =
        assertEquals("input \"$input\"", MoneyParseResult.Success(paisa), MoneyParser.parse(input))

    private fun error(input: String, error: MoneyParseError) =
        assertEquals("input \"$input\"", MoneyParseResult.Failure(error), MoneyParser.parse(input))

    @Test
    fun asciiDigits() {
        ok("120", 12_000)
        ok("0", 0)
        ok("12.5", 1_250)
        ok("12.50", 1_250)
        ok("12.05", 1_205)
    }

    @Test
    fun banglaDigits() {
        ok("১২০", 12_000)
        ok("১২.৫০", 1_250)
        ok("১2০", 12_000)
    }

    @Test
    fun decimalPointAtEitherEnd() {
        ok(".5", 50)
        ok("12.", 1_200)
    }

    @Test
    fun groupingSymbolAndWords_areIgnored() {
        ok("১,২৫০", 125_000)
        ok("1,23,456.50", 12_345_650)
        ok("৳১২০", 12_000)
        ok("৳ ১২০", 12_000)
        ok("১২০ টাকা", 12_000)
        ok("120tk", 12_000)
        ok("120 Tk", 12_000)
        ok("  ১২০  ", 12_000)
    }

    @Test
    fun leadingZeros() {
        ok("007", 700)
        ok("0000000000000000000000001", 100)
    }

    @Test
    fun empty() {
        error("", MoneyParseError.EMPTY)
        error("   ", MoneyParseError.EMPTY)
    }

    @Test
    fun invalid() {
        error(".", MoneyParseError.INVALID)
        error("৳", MoneyParseError.INVALID)
        error("টাকা", MoneyParseError.INVALID)
        error("abc", MoneyParseError.INVALID)
        error("১২ক", MoneyParseError.INVALID)
        error("1.2.3", MoneyParseError.INVALID)
        error("-5", MoneyParseError.INVALID)
        error("1e5", MoneyParseError.INVALID)
    }

    @Test
    fun tooManyDecimals() {
        error("12.505", MoneyParseError.TOO_MANY_DECIMALS)
    }

    @Test
    fun largeAmounts() {
        ok("999999999.99", MoneyParser.MAX_PAISA)
        error("1000000000", MoneyParseError.TOO_LARGE)
        error("99999999999999999999999999", MoneyParseError.TOO_LARGE)
    }
}
