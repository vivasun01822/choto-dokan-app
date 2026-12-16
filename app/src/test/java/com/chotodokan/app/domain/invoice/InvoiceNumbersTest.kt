package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class InvoiceNumbersTest {

    @Test
    fun firstOfYear() {
        assertEquals("2026-0001", InvoiceNumbers.next(2026, null))
    }

    @Test
    fun sequential() {
        assertEquals("2026-0042", InvoiceNumbers.next(2026, 41))
    }

    @Test
    fun beyondFourDigits_growsLonger() {
        assertEquals("2026-9999", InvoiceNumbers.next(2026, 9998))
        assertEquals("2026-10000", InvoiceNumbers.next(2026, 9999))
    }

    @Test
    fun likePattern() {
        assertEquals("2027-%", InvoiceNumbers.likePatternForYear(2027))
    }

    @Test
    fun sqlSequenceStart_pointsAfterYearPrefix() {
        val number = InvoiceNumbers.format(2026, 7)
        assertEquals("0007", number.substring(InvoiceNumbers.SQL_SEQUENCE_START - 1))
    }

    @Test
    fun invalidArguments_areRejected() {
        assertThrows(IllegalArgumentException::class.java) { InvoiceNumbers.format(26, 1) }
        assertThrows(IllegalArgumentException::class.java) { InvoiceNumbers.format(2026, 0) }
    }
}
