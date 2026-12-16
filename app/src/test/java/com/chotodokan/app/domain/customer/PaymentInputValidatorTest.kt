package com.chotodokan.app.domain.customer

import org.junit.Assert.assertEquals
import org.junit.Test

class PaymentInputValidatorTest {

    private fun check(text: String, limit: Long) = PaymentInputValidator.validate(text, limit)

    private fun error(text: String, limit: Long): PaymentInputError =
        (check(text, limit) as PaymentInputResult.Invalid).error

    @Test
    fun amountWithinDue_isValid_inPaisa() {
        assertEquals(PaymentInputResult.Valid(50_000), check("৫০০", 120_000))
        assertEquals(PaymentInputResult.Valid(12_050), check("120.50", 120_000))
        assertEquals(PaymentInputResult.Valid(120_000), check("১,২০০ টাকা", 120_000))
    }

    @Test
    fun exactlyTheDue_isValid() {
        assertEquals(PaymentInputResult.Valid(120_000), check("১২০০", 120_000))
    }

    @Test
    fun aboveDue_isRejected() {
        assertEquals(PaymentInputError.EXCEEDS_DUE, error("১২০০.০১", 120_000))
        assertEquals(PaymentInputError.EXCEEDS_DUE, error("99999999999999", 120_000))
    }

    @Test
    fun zeroAndEmpty_areRejected() {
        assertEquals(PaymentInputError.ZERO, error("০", 120_000))
        assertEquals(PaymentInputError.ZERO, error("0.00", 120_000))
        assertEquals(PaymentInputError.EMPTY, error("  ", 120_000))
    }

    @Test
    fun badText_isRejected() {
        assertEquals(PaymentInputError.INVALID, error("পাঁচশো", 120_000))
        assertEquals(PaymentInputError.INVALID, error("-50", 120_000))
        assertEquals(PaymentInputError.TOO_MANY_DECIMALS, error("10.555", 120_000))
    }

    @Test
    fun noDue_rejectsAnyAmount() {
        assertEquals(PaymentInputError.NO_DUE, error("১০", 0))
        assertEquals(PaymentInputError.NO_DUE, error("১০", -5_000))
    }

    @Test
    fun dueStatus() {
        assertEquals(DueStatus.OWES, DueStatus.of(1))
        assertEquals(DueStatus.SETTLED, DueStatus.of(0))
        assertEquals(DueStatus.SHOP_OWES, DueStatus.of(-1))
    }
}
