package com.chotodokan.app.domain.invoice

/**
 * One line of an invoice being written. Name, unit and prices are copied from the product
 * when it is added; the sale price may then be changed for this invoice only (A8).
 * Amounts are paisa (ADR-06).
 */
data class DraftLine(
    /** The product this line came from (informational only, never a live link). */
    val productId: Long,
    val name: String,
    val unit: String,
    val quantity: Int,
    val unitPricePaisa: Long,
    val unitCostPaisa: Long,
) {
    /** True when this line sells below the product's cost: allowed, but shown with a warning (A7). */
    val isBelowCost: Boolean get() = unitPricePaisa < unitCostPaisa
}

/**
 * Lines of a new invoice (Milestone 5), as an immutable value. Plain Kotlin so the rules are
 * unit-tested on the JVM: adding a product that is already on the invoice raises its quantity
 * instead of adding a second line; quantity stays between 1 and [MAX_QUANTITY] (whole numbers,
 * A2); a line is removed only on purpose with [remove].
 */
data class InvoiceDraft(val lines: List<DraftLine> = emptyList()) {

    val isEmpty: Boolean get() = lines.isEmpty()

    /** Adds one of a product, or one more if it is already on the invoice. */
    fun addProduct(productId: Long, name: String, unit: String, salePricePaisa: Long, costPricePaisa: Long): InvoiceDraft {
        val existing = lines.indexOfFirst { it.productId == productId }
        if (existing >= 0) return increment(existing)
        return copy(lines = lines + DraftLine(productId, name, unit, 1, salePricePaisa, costPricePaisa))
    }

    fun increment(index: Int): InvoiceDraft = setQuantity(index, (lines.getOrNull(index)?.quantity ?: 0) + 1)

    fun decrement(index: Int): InvoiceDraft = setQuantity(index, (lines.getOrNull(index)?.quantity ?: 0) - 1)

    /** Sets a quantity, kept within 1..[MAX_QUANTITY]. An index that does not exist changes nothing. */
    fun setQuantity(index: Int, quantity: Int): InvoiceDraft = updateLine(index) {
        it.copy(quantity = quantity.coerceIn(1, MAX_QUANTITY))
    }

    /** Sets this invoice's sale price for one line. Negative prices are ignored. */
    fun setPrice(index: Int, unitPricePaisa: Long): InvoiceDraft {
        if (unitPricePaisa < 0) return this
        return updateLine(index) { it.copy(unitPricePaisa = unitPricePaisa) }
    }

    fun remove(index: Int): InvoiceDraft {
        if (index !in lines.indices) return this
        return copy(lines = lines.filterIndexed { i, _ -> i != index })
    }

    /** The lines as calculator input. */
    fun calculatorLines(): List<InvoiceLineInput> = lines.map { InvoiceLineInput(it.quantity, it.unitPricePaisa, it.unitCostPaisa) }

    private inline fun updateLine(index: Int, change: (DraftLine) -> DraftLine): InvoiceDraft {
        if (index !in lines.indices) return this
        return copy(lines = lines.mapIndexed { i, line -> if (i == index) change(line) else line })
    }

    companion object {
        /** Largest quantity on one line; far above any real sale, small enough that totals never overflow. */
        const val MAX_QUANTITY = 99_999
    }
}
