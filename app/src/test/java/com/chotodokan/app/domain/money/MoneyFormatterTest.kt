package com.chotodokan.app.domain.money

import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyFormatterTest {

    @Test
    fun zero() {
        assertEquals("৳০", MoneyFormatter.format(0))
    }

    @Test
    fun paisaOnly() {
        assertEquals("৳০.০৫", MoneyFormatter.format(5))
        assertEquals("৳০.৫০", MoneyFormatter.format(50))
    }

    @Test
    fun wholeTaka_hasNoDecimals() {
        assertEquals("৳১", MoneyFormatter.format(100))
        assertEquals("৳১২০", MoneyFormatter.format(12_000))
        assertEquals("৳১,২৫০", MoneyFormatter.format(125_000))
    }

    @Test
    fun takaAndPaisa() {
        assertEquals("৳১২.৫০", MoneyFormatter.format(1_250))
        assertEquals("৳১২০.০৫", MoneyFormatter.format(12_005))
    }

    @Test
    fun southAsianGrouping() {
        assertEquals("৳৯৯৯", MoneyFormatter.format(99_900))
        assertEquals("৳১,০০০", MoneyFormatter.format(100_000))
        assertEquals("৳১২,৩৪৫", MoneyFormatter.format(1_234_500))
        assertEquals("৳১,২৩,৪৫৬.৫০", MoneyFormatter.format(12_345_650))
        assertEquals("৳১২,৩৪,৫৬,৭৮৯", MoneyFormatter.format(12_345_678_900))
    }

    @Test
    fun withoutSymbol() {
        assertEquals("১,২৫০", MoneyFormatter.format(125_000, withSymbol = false))
    }

    @Test
    fun negative() {
        assertEquals("-৳৫০", MoneyFormatter.format(-5_000))
        assertEquals("-৳০.৫০", MoneyFormatter.format(-50))
    }

    @Test
    fun largestValues_doNotOverflow() {
        assertEquals("৳৯২,২৩,৩৭,২০,৩৬,৮৫,৪৭,৭৫৮.০৭", MoneyFormatter.format(Long.MAX_VALUE))
        assertEquals("-৳৯২,২৩,৩৭,২০,৩৬,৮৫,৪৭,৭৫৮.০৮", MoneyFormatter.format(Long.MIN_VALUE))
    }

    @Test
    fun grouping_ofPlainDigits() {
        assertEquals("1", MoneyFormatter.groupSouthAsian("1"))
        assertEquals("1,000", MoneyFormatter.groupSouthAsian("1000"))
        assertEquals("10,000", MoneyFormatter.groupSouthAsian("10000"))
        assertEquals("1,00,000", MoneyFormatter.groupSouthAsian("100000"))
        assertEquals("12,34,56,789", MoneyFormatter.groupSouthAsian("123456789"))
    }

    @Test
    fun forInput_hasNoGroupingOrSymbol() {
        assertEquals("১২০.৫০", MoneyFormatter.formatForInput(12_050))
        assertEquals("১২৫০", MoneyFormatter.formatForInput(125_000))
        assertEquals("০", MoneyFormatter.formatForInput(0))
    }

    @Test
    fun forInput_isReadBackByParser() {
        for (paisa in listOf(0L, 5L, 50L, 12_050L, 125_000L, MoneyParser.MAX_PAISA)) {
            assertEquals(MoneyParseResult.Success(paisa), MoneyParser.parse(MoneyFormatter.formatForInput(paisa)))
            assertEquals(MoneyParseResult.Success(paisa), MoneyParser.parse(MoneyFormatter.format(paisa)))
        }
    }
}
