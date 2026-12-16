package com.chotodokan.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BanglaDigitsTest {

    @Test
    fun toBangla_convertsEveryDigit() {
        assertEquals("০১২৩৪৫৬৭৮৯", BanglaDigits.toBangla("0123456789"))
    }

    @Test
    fun toAscii_convertsEveryDigit() {
        assertEquals("0123456789", BanglaDigits.toAscii("০১২৩৪৫৬৭৮৯"))
    }

    @Test
    fun otherCharacters_areUnchanged() {
        assertEquals("৳১,২৫০.৫০ টাকা", BanglaDigits.toBangla("৳1,250.50 টাকা"))
        assertEquals("লাল বালতি 120", BanglaDigits.toAscii("লাল বালতি ১২০"))
    }

    @Test
    fun mixedDigits_becomeAscii() {
        assertEquals("1250", BanglaDigits.toAscii("১2৫0"))
    }

    @Test
    fun numbers_areConverted() {
        assertEquals("৪২০", BanglaDigits.toBangla(420))
        assertEquals("-৫", BanglaDigits.toBangla(-5L))
        assertEquals("৯২২৩৩৭২০৩৬৮৫৪৭৭৫৮০৭", BanglaDigits.toBangla(Long.MAX_VALUE))
    }

    @Test
    fun roundTrip_keepsText() {
        val text = "2026-0042"
        assertEquals(text, BanglaDigits.toAscii(BanglaDigits.toBangla(text)))
    }

    @Test
    fun emptyText_staysEmpty() {
        assertEquals("", BanglaDigits.toBangla(""))
        assertEquals("", BanglaDigits.toAscii(""))
    }

    @Test
    fun digitChecks() {
        assertTrue(BanglaDigits.isBanglaDigit('৭'))
        assertFalse(BanglaDigits.isBanglaDigit('7'))
        assertTrue(BanglaDigits.isAnyDigit('7'))
        assertTrue(BanglaDigits.isAnyDigit('৭'))
        assertFalse(BanglaDigits.isAnyDigit('ক'))
    }
}
