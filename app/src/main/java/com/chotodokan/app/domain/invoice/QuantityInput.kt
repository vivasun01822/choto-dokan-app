package com.chotodokan.app.domain.invoice

import com.chotodokan.app.domain.BanglaDigits

/** Why a typed quantity was rejected. */
enum class QuantityInputError { INVALID, OUT_OF_RANGE }

/**
 * Reads a quantity typed on the new-invoice screen. Whole numbers only (A2), ASCII or Bengali
 * digits, between 1 and [InvoiceDraft.MAX_QUANTITY].
 */
object QuantityInput {

    sealed interface Result {
        data class Valid(val quantity: Int) : Result
        data class Invalid(val error: QuantityInputError) : Result
    }

    fun parse(text: String): Result {
        val digits = BanglaDigits.toAscii(text.trim())
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return Result.Invalid(QuantityInputError.INVALID)
        // More digits than any allowed quantity has: out of range, without overflowing Int.
        if (digits.trimStart('0').length > InvoiceDraft.MAX_QUANTITY.toString().length) {
            return Result.Invalid(QuantityInputError.OUT_OF_RANGE)
        }
        val quantity = digits.toInt()
        return if (quantity in 1..InvoiceDraft.MAX_QUANTITY) {
            Result.Valid(quantity)
        } else {
            Result.Invalid(QuantityInputError.OUT_OF_RANGE)
        }
    }
}
