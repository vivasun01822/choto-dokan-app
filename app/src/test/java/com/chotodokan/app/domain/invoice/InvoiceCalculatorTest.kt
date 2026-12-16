package com.chotodokan.app.domain.invoice

import org.junit.Assert.assertEquals
import org.junit.Test

class InvoiceCalculatorTest {

    private fun line(quantity: Int, price: Long, cost: Long = 0) = InvoiceLineInput(quantity, price, cost)

    private fun valid(
        lines: List<InvoiceLineInput>,
        discount: Long = 0,
        paid: Long,
        walkIn: Boolean = false,
    ): InvoiceTotals {
        val result = InvoiceCalculator.calculate(lines, discount, paid, walkIn)
        check(result is InvoiceCalculation.Valid) { "Expected valid, got $result" }
        return result.totals
    }

    private fun error(
        lines: List<InvoiceLineInput>,
        discount: Long = 0,
        paid: Long = 0,
        walkIn: Boolean = false,
    ): InvoiceError {
        val result = InvoiceCalculator.calculate(lines, discount, paid, walkIn)
        check(result is InvoiceCalculation.Invalid) { "Expected invalid, got $result" }
        return result.error
    }

    @Test
    fun typicalInvoice() {
        // 3 buckets at ৳120 (cost ৳90) + 2 mugs at ৳35.50 (cost ৳25), ৳11 discount, ৳300 paid.
        val totals = valid(
            lines = listOf(line(3, 12_000, 9_000), line(2, 3_550, 2_500)),
            discount = 1_100,
            paid = 30_000,
        )
        assertEquals(listOf(36_000L, 7_100L), totals.lineTotalsPaisa)
        assertEquals(43_100, totals.subtotalPaisa)
        assertEquals(1_100, totals.discountPaisa)
        assertEquals(42_000, totals.totalPaisa)
        assertEquals(30_000, totals.paidPaisa)
        assertEquals(12_000, totals.duePaisa)
        assertEquals(32_000, totals.costPaisa)
        assertEquals(43_100 - 32_000 - 1_100L, totals.profitPaisa)
    }

    @Test
    fun zeroPriceLines_areAllowed() {
        val totals = valid(listOf(line(1, 0, 0)), paid = 0)
        assertEquals(0, totals.subtotalPaisa)
        assertEquals(0, totals.totalPaisa)
        assertEquals(0, totals.duePaisa)
        assertEquals(0, totals.profitPaisa)
    }

    @Test
    fun zeroPaid_leavesFullDue() {
        val totals = valid(listOf(line(1, 5_000)), paid = 0)
        assertEquals(5_000, totals.duePaisa)
    }

    @Test
    fun discountEqualToSubtotal_isAllowed() {
        val totals = valid(listOf(line(2, 5_000)), discount = 10_000, paid = 0)
        assertEquals(0, totals.totalPaisa)
    }

    @Test
    fun discountAboveSubtotal_isRejected() {
        assertEquals(InvoiceError.DISCOUNT_EXCEEDS_SUBTOTAL, error(listOf(line(2, 5_000)), discount = 10_001))
    }

    @Test
    fun negativeDiscount_isRejected() {
        assertEquals(InvoiceError.NEGATIVE_DISCOUNT, error(listOf(line(1, 5_000)), discount = -1))
    }

    @Test
    fun paidAboveTotal_isRejected() {
        assertEquals(InvoiceError.PAID_EXCEEDS_TOTAL, error(listOf(line(1, 5_000)), discount = 100, paid = 4_901))
    }

    @Test
    fun negativePaid_isRejected() {
        assertEquals(InvoiceError.NEGATIVE_PAID, error(listOf(line(1, 5_000)), paid = -1))
    }

    @Test
    fun walkIn_mustPayInFull() {
        assertEquals(InvoiceError.WALK_IN_NOT_FULLY_PAID, error(listOf(line(1, 5_000)), paid = 4_999, walkIn = true))
        assertEquals(5_000, valid(listOf(line(1, 5_000)), paid = 5_000, walkIn = true).paidPaisa)
    }

    @Test
    fun noLines_isRejected() {
        assertEquals(InvoiceError.NO_LINES, error(emptyList()))
    }

    @Test
    fun zeroOrNegativeQuantity_isRejected() {
        assertEquals(InvoiceError.QUANTITY_NOT_POSITIVE, error(listOf(line(0, 5_000))))
        assertEquals(InvoiceError.QUANTITY_NOT_POSITIVE, error(listOf(line(-2, 5_000))))
    }

    @Test
    fun negativePriceOrCost_isRejected() {
        assertEquals(InvoiceError.NEGATIVE_PRICE, error(listOf(line(1, -1))))
        assertEquals(InvoiceError.NEGATIVE_COST, error(listOf(line(1, 100, -1))))
    }

    @Test
    fun sellingBelowCost_givesNegativeProfit() {
        val totals = valid(listOf(line(1, 8_000, 9_000)), paid = 8_000)
        assertEquals(-1_000, totals.profitPaisa)
    }

    @Test
    fun largeAmounts_areExact() {
        // 1,000 items at ৳৯,৯৯,৯৯,৯৯৯.৯৯ each.
        val price = 99_999_999_999L
        val totals = valid(listOf(line(1_000, price, price - 1)), discount = 1, paid = 0)
        assertEquals(price * 1_000, totals.subtotalPaisa)
        assertEquals(price * 1_000 - 1, totals.totalPaisa)
        assertEquals(1_000L - 1, totals.profitPaisa)
    }

    @Test
    fun overflow_isRejectedNotWrapped() {
        assertEquals(InvoiceError.AMOUNT_TOO_LARGE, error(listOf(line(Int.MAX_VALUE, Long.MAX_VALUE / 2))))
        assertEquals(
            InvoiceError.AMOUNT_TOO_LARGE,
            error(listOf(line(1, Long.MAX_VALUE), line(1, 1))),
        )
    }

    @Test
    fun extremeCostAndDiscount_stayExact() {
        // Profit = total - cost, both within 0..Long.MAX_VALUE, so it cannot overflow.
        val totals = valid(listOf(line(1, Long.MAX_VALUE, Long.MAX_VALUE)), discount = Long.MAX_VALUE, paid = 0)
        assertEquals(0, totals.totalPaisa)
        assertEquals(-Long.MAX_VALUE, totals.profitPaisa)
    }
}
