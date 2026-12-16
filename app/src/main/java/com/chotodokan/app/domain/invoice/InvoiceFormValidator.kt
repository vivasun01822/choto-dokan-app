package com.chotodokan.app.domain.invoice

import com.chotodokan.app.domain.money.MoneyParseError
import com.chotodokan.app.domain.money.MoneyParseResult
import com.chotodokan.app.domain.money.MoneyParser

/** Why the ছাড় (discount) or জমা (paid) field was rejected. Each maps to one Bengali message. */
enum class InvoiceAmountError {
    /** জমা left empty for a saved customer: 0 must be typed on purpose, so no due is created by mistake. */
    EMPTY,
    INVALID,
    TOO_MANY_DECIMALS,
    TOO_LARGE,

    /** ছাড় is more than উপমোট. */
    DISCOUNT_EXCEEDS_SUBTOTAL,

    /** জমা is more than মোট. */
    PAID_EXCEEDS_TOTAL,
}

/** Everything wrong with the new-invoice form at once, so every field can show its message. */
data class InvoiceFormErrors(
    val noLines: Boolean = false,
    val discount: InvoiceAmountError? = null,
    val paid: InvoiceAmountError? = null,
    /** The totals do not fit in a Long. Not reachable with amounts a user can type. */
    val tooLarge: Boolean = false,
)

sealed interface InvoiceFormResult {
    data class Valid(val totals: InvoiceTotals) : InvoiceFormResult
    data class Invalid(val errors: InvoiceFormErrors) : InvoiceFormResult
}

/** Numbers shown live under the lines while the invoice is written. Amounts are paisa. */
data class InvoiceSummary(
    val subtotalPaisa: Long,
    val discountPaisa: Long,
    val totalPaisa: Long,
    val paidPaisa: Long,
    val duePaisa: Long,
)

/**
 * Checks the new-invoice form (Milestone 5) and turns its text fields into paisa.
 *
 * - ছাড় may be left empty (no discount) and may not exceed উপমোট.
 * - A walk-in (সাধারণ ক্রেতা) always pays the full total (A5): the জমা field is not used.
 * - For a saved customer, জমা must be typed (০ is fine) and may not exceed মোট; the rest becomes due.
 *
 * The final totals come from [InvoiceCalculator], the same code `InvoiceRepository` runs again
 * before saving, so the screen and the database can never disagree.
 */
object InvoiceFormValidator {

    fun validate(draft: InvoiceDraft, discountText: String, paidText: String, isWalkIn: Boolean): InvoiceFormResult {
        val subtotal = subtotalOrNull(draft) ?: return invalid(InvoiceFormErrors(tooLarge = true))

        val discount = parseAmount(discountText, emptyMeansZero = true)
        val discountError = when {
            discount.error != null -> discount.error
            discount.paisa > subtotal -> InvoiceAmountError.DISCOUNT_EXCEEDS_SUBTOTAL
            else -> null
        }
        val total = if (discountError == null) subtotal - discount.paisa else subtotal

        val paidError = if (isWalkIn) {
            null
        } else {
            val paid = parseAmount(paidText, emptyMeansZero = false)
            when {
                paid.error != null -> paid.error
                discountError == null && paid.paisa > total -> InvoiceAmountError.PAID_EXCEEDS_TOTAL
                else -> null
            }
        }

        val errors = InvoiceFormErrors(noLines = draft.isEmpty, discount = discountError, paid = paidError)
        if (errors != InvoiceFormErrors()) return invalid(errors)

        val paidPaisa = if (isWalkIn) total else parseAmount(paidText, emptyMeansZero = false).paisa
        return when (
            val calculation = InvoiceCalculator.calculate(draft.calculatorLines(), discount.paisa, paidPaisa, isWalkIn)
        ) {
            is InvoiceCalculation.Valid -> InvoiceFormResult.Valid(calculation.totals)
            is InvoiceCalculation.Invalid -> invalid(calculation.error.toFormErrors())
        }
    }

    /**
     * Live numbers for the screen while the user types. Unreadable or too-large entries count as
     * ০ here (their message is shown when saving), so the numbers never go negative.
     * Null only if the subtotal does not fit in a Long.
     */
    fun summary(draft: InvoiceDraft, discountText: String, paidText: String, isWalkIn: Boolean): InvoiceSummary? {
        val subtotal = subtotalOrNull(draft) ?: return null
        val discount = parseAmount(discountText, emptyMeansZero = true).paisa.coerceIn(0, subtotal)
        val total = subtotal - discount
        val paid = if (isWalkIn) total else parseAmount(paidText, emptyMeansZero = true).paisa.coerceIn(0, total)
        return InvoiceSummary(subtotal, discount, total, paid, total - paid)
    }

    private fun subtotalOrNull(draft: InvoiceDraft): Long? = try {
        draft.lines.fold(0L) { sum, line -> Math.addExact(sum, Math.multiplyExact(line.unitPricePaisa, line.quantity.toLong())) }
    } catch (overflow: ArithmeticException) {
        null
    }

    private class Parsed(val paisa: Long, val error: InvoiceAmountError?)

    private fun parseAmount(text: String, emptyMeansZero: Boolean): Parsed =
        when (val parsed = MoneyParser.parse(text)) {
            is MoneyParseResult.Success -> Parsed(parsed.paisa, null)
            is MoneyParseResult.Failure -> when (parsed.error) {
                MoneyParseError.EMPTY -> if (emptyMeansZero) Parsed(0, null) else Parsed(0, InvoiceAmountError.EMPTY)
                MoneyParseError.INVALID -> Parsed(0, InvoiceAmountError.INVALID)
                MoneyParseError.TOO_MANY_DECIMALS -> Parsed(0, InvoiceAmountError.TOO_MANY_DECIMALS)
                MoneyParseError.TOO_LARGE -> Parsed(0, InvoiceAmountError.TOO_LARGE)
            }
        }

    /** Calculator errors that the checks above do not already catch. */
    private fun InvoiceError.toFormErrors(): InvoiceFormErrors = when (this) {
        InvoiceError.NO_LINES -> InvoiceFormErrors(noLines = true)
        InvoiceError.NEGATIVE_DISCOUNT, InvoiceError.DISCOUNT_EXCEEDS_SUBTOTAL ->
            InvoiceFormErrors(discount = InvoiceAmountError.DISCOUNT_EXCEEDS_SUBTOTAL)
        InvoiceError.NEGATIVE_PAID, InvoiceError.PAID_EXCEEDS_TOTAL, InvoiceError.WALK_IN_NOT_FULLY_PAID ->
            InvoiceFormErrors(paid = InvoiceAmountError.PAID_EXCEEDS_TOTAL)
        InvoiceError.QUANTITY_NOT_POSITIVE, InvoiceError.NEGATIVE_PRICE, InvoiceError.NEGATIVE_COST,
        InvoiceError.AMOUNT_TOO_LARGE,
        -> InvoiceFormErrors(tooLarge = true)
    }

    private fun invalid(errors: InvoiceFormErrors) = InvoiceFormResult.Invalid(errors)
}
