package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceFormValidatorTest {

    /** 2 × ৳120.50 + 1 × ৳50 = ৳291.00 */
    private val draft = InvoiceDraft()
        .addProduct(1, "বালতি", "পিস", 12_050, 9_000).increment(0)
        .addProduct(2, "মগ", "পিস", 5_000, 3_000)

    private fun valid(discount: String, paid: String, walkIn: Boolean = false): InvoiceTotals {
        val result = InvoiceFormValidator.validate(draft, discount, paid, walkIn)
        check(result is InvoiceFormResult.Valid) { "Expected valid, got $result" }
        return result.totals
    }

    private fun errors(d: InvoiceDraft = draft, discount: String = "", paid: String = "0", walkIn: Boolean = false): InvoiceFormErrors {
        val result = InvoiceFormValidator.validate(d, discount, paid, walkIn)
        check(result is InvoiceFormResult.Invalid) { "Expected invalid, got $result" }
        return result.errors
    }

    @Test
    fun totals_correctToThePaisa() {
        val totals = valid(discount = "১০.২৫", paid = "100")
        assertEquals(29_100, totals.subtotalPaisa)
        assertEquals(1_025, totals.discountPaisa)
        assertEquals(28_075, totals.totalPaisa)
        assertEquals(10_000, totals.paidPaisa)
        assertEquals(18_075, totals.duePaisa)
        assertEquals(listOf(24_100L, 5_000L), totals.lineTotalsPaisa)
    }

    @Test
    fun emptyDiscount_meansNone() {
        assertEquals(0, valid(discount = "", paid = "0").discountPaisa)
        assertEquals(0, valid(discount = "  ", paid = "0").discountPaisa)
    }

    @Test
    fun paid_mustBeTypedForASavedCustomer_zeroIsFine() {
        assertEquals(InvoiceAmountError.EMPTY, errors(paid = "").paid)
        assertEquals(29_100, valid(discount = "", paid = "০").duePaisa)
    }

    @Test
    fun walkIn_alwaysPaysTheWholeTotal_andIgnoresThePaidField() {
        val totals = valid(discount = "1", paid = "", walkIn = true)
        assertEquals(29_000, totals.totalPaisa)
        assertEquals(29_000, totals.paidPaisa)
        assertEquals(0, totals.duePaisa)
        assertEquals(0, valid(discount = "", paid = "abc", walkIn = true).duePaisa)
    }

    @Test
    fun discountAboveSubtotal_isRejected_equalIsFine() {
        assertEquals(InvoiceAmountError.DISCOUNT_EXCEEDS_SUBTOTAL, errors(discount = "291.01").discount)
        assertEquals(0, valid(discount = "291", paid = "0").totalPaisa)
    }

    @Test
    fun paidAboveTotal_isRejected_equalIsFine() {
        assertEquals(InvoiceAmountError.PAID_EXCEEDS_TOTAL, errors(discount = "1", paid = "290.01").paid)
        assertEquals(0, valid(discount = "1", paid = "290").duePaisa)
    }

    @Test
    fun unreadableAmounts_areReported() {
        assertEquals(InvoiceAmountError.INVALID, errors(discount = "abc").discount)
        assertEquals(InvoiceAmountError.TOO_MANY_DECIMALS, errors(paid = "1.555").paid)
        assertEquals(InvoiceAmountError.TOO_LARGE, errors(paid = "999999999999").paid)
    }

    @Test
    fun noLines_isReported_withOtherErrorsAtOnce() {
        val e = errors(d = InvoiceDraft(), discount = "x", paid = "")
        assertTrue(e.noLines)
        assertEquals(InvoiceAmountError.INVALID, e.discount)
        assertEquals(InvoiceAmountError.EMPTY, e.paid)
    }

    @Test
    fun overflowingSubtotal_isReportedAsTooLarge() {
        var huge = InvoiceDraft()
        for (id in 1L..1_000L) huge = huge.addProduct(id, "x$id", "পিস", 99_999_999_999, 0).setQuantity((id - 1).toInt(), InvoiceDraft.MAX_QUANTITY)
        assertTrue(errors(d = huge).tooLarge)
        assertNull(InvoiceFormValidator.summary(huge, "", "", isWalkIn = false))
    }

    @Test
    fun summary_isLenientWhileTyping() {
        val s = InvoiceFormValidator.summary(draft, discountText = "abc", paidText = "999999", isWalkIn = false)!!
        assertEquals(InvoiceSummary(29_100, 0, 29_100, 29_100, 0), s)

        val partial = InvoiceFormValidator.summary(draft, discountText = "1", paidText = "", isWalkIn = false)!!
        assertEquals(InvoiceSummary(29_100, 100, 29_000, 0, 29_000), partial)

        val walkIn = InvoiceFormValidator.summary(draft, discountText = "", paidText = "", isWalkIn = true)!!
        assertEquals(0, walkIn.duePaisa)
        assertEquals(29_100, walkIn.paidPaisa)
    }

    @Test
    fun formAndRepositoryUseTheSameCalculator() {
        // The repository recomputes with InvoiceCalculator; the form's totals must be identical.
        val form = valid(discount = "5.5", paid = "100")
        val calc = InvoiceCalculator.calculate(draft.calculatorLines(), 550, 10_000, isWalkIn = false)
        assertEquals(InvoiceCalculation.Valid(form), calc)
    }

}
