package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Test

class QuantityInputTest {

    private fun valid(n: Int) = QuantityInput.Result.Valid(n)
    private fun invalid(e: QuantityInputError) = QuantityInput.Result.Invalid(e)

    @Test
    fun acceptsAsciiAndBengaliWholeNumbers() {
        assertEquals(valid(5), QuantityInput.parse("5"))
        assertEquals(valid(12), QuantityInput.parse(" ১২ "))
        assertEquals(valid(7), QuantityInput.parse("007"))
        assertEquals(valid(InvoiceDraft.MAX_QUANTITY), QuantityInput.parse("৯৯৯৯৯"))
    }

    @Test
    fun rejectsFractionsAndText() {
        for (text in listOf("", " ", "1.5", "২.০", "-1", "abc", "1,000")) {
            assertEquals(text, invalid(QuantityInputError.INVALID), QuantityInput.parse(text))
        }
    }

    @Test
    fun rejectsZeroAndTooLarge_withoutOverflow() {
        assertEquals(invalid(QuantityInputError.OUT_OF_RANGE), QuantityInput.parse("0"))
        assertEquals(invalid(QuantityInputError.OUT_OF_RANGE), QuantityInput.parse("100000"))
        assertEquals(invalid(QuantityInputError.OUT_OF_RANGE), QuantityInput.parse("99999999999999999999"))
    }
}
