package com.chotodokan.app.domain.invoice

/** One line of an invoice, as entered. Amounts are paisa (ADR-06). */
data class InvoiceLineInput(
    val quantity: Int,
    val unitPricePaisa: Long,
    val unitCostPaisa: Long,
)

/** Totals of a valid invoice. All amounts are paisa. */
data class InvoiceTotals(
    /** Line total for each input line, in the same order: quantity × unit price. */
    val lineTotalsPaisa: List<Long>,
    val subtotalPaisa: Long,
    val discountPaisa: Long,
    /** subtotal − discount. */
    val totalPaisa: Long,
    val paidPaisa: Long,
    /** total − paid: what the customer still owes on this invoice. */
    val duePaisa: Long,
    /** Σ unit cost × quantity. */
    val costPaisa: Long,
    /** total − cost (= subtotal − cost − discount). Negative when sold below cost (allowed, A7). */
    val profitPaisa: Long,
)

/** Why an invoice cannot be saved. */
enum class InvoiceError {
    NO_LINES,
    QUANTITY_NOT_POSITIVE,
    NEGATIVE_PRICE,
    NEGATIVE_COST,
    NEGATIVE_DISCOUNT,
    DISCOUNT_EXCEEDS_SUBTOTAL,
    NEGATIVE_PAID,
    PAID_EXCEEDS_TOTAL,

    /** A walk-in (সাধারণ ক্রেতা) invoice must be paid in full (A5). */
    WALK_IN_NOT_FULLY_PAID,

    /** An amount does not fit in a Long. Not reachable with amounts a user can type. */
    AMOUNT_TOO_LARGE,
}

sealed interface InvoiceCalculation {
    data class Valid(val totals: InvoiceTotals) : InvoiceCalculation
    data class Invalid(val error: InvoiceError) : InvoiceCalculation
}

/**
 * Validates an invoice and computes its totals (docs/03-database-schema.md §3.3).
 * Plain Kotlin with whole-paisa arithmetic, so totals are exact and need no rounding.
 * Used by the new-invoice screen for live totals and by `InvoiceRepository` before saving.
 */
object InvoiceCalculator {

    fun calculate(
        lines: List<InvoiceLineInput>,
        discountPaisa: Long,
        paidPaisa: Long,
        isWalkIn: Boolean,
    ): InvoiceCalculation {
        if (lines.isEmpty()) return invalid(InvoiceError.NO_LINES)
        if (discountPaisa < 0) return invalid(InvoiceError.NEGATIVE_DISCOUNT)
        if (paidPaisa < 0) return invalid(InvoiceError.NEGATIVE_PAID)

        val lineTotals = ArrayList<Long>(lines.size)
        var subtotal = 0L
        var cost = 0L
        try {
            for (line in lines) {
                if (line.quantity < 1) return invalid(InvoiceError.QUANTITY_NOT_POSITIVE)
                if (line.unitPricePaisa < 0) return invalid(InvoiceError.NEGATIVE_PRICE)
                if (line.unitCostPaisa < 0) return invalid(InvoiceError.NEGATIVE_COST)
                val lineTotal = Math.multiplyExact(line.unitPricePaisa, line.quantity.toLong())
                lineTotals.add(lineTotal)
                subtotal = Math.addExact(subtotal, lineTotal)
                cost = Math.addExact(cost, Math.multiplyExact(line.unitCostPaisa, line.quantity.toLong()))
            }
        } catch (overflow: ArithmeticException) {
            return invalid(InvoiceError.AMOUNT_TOO_LARGE)
        }

        if (discountPaisa > subtotal) return invalid(InvoiceError.DISCOUNT_EXCEEDS_SUBTOTAL)
        val total = subtotal - discountPaisa
        if (paidPaisa > total) return invalid(InvoiceError.PAID_EXCEEDS_TOTAL)
        if (isWalkIn && paidPaisa != total) return invalid(InvoiceError.WALK_IN_NOT_FULLY_PAID)

        // total and cost are both in 0..Long.MAX_VALUE, so their difference cannot overflow.
        val profit = total - cost

        return InvoiceCalculation.Valid(
            InvoiceTotals(
                lineTotalsPaisa = lineTotals,
                subtotalPaisa = subtotal,
                discountPaisa = discountPaisa,
                totalPaisa = total,
                paidPaisa = paidPaisa,
                duePaisa = total - paidPaisa,
                costPaisa = cost,
                profitPaisa = profit,
            ),
        )
    }

    private fun invalid(error: InvoiceError) = InvoiceCalculation.Invalid(error)
}
