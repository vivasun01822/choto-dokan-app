package com.chotodokan.app.domain.customer

import com.chotodokan.app.domain.money.MoneyParseError
import com.chotodokan.app.domain.money.MoneyParseResult
import com.chotodokan.app.domain.money.MoneyParser

/** Why a payment (টাকা জমা) amount was rejected. Each maps to one Bengali message. */
enum class PaymentInputError {
    EMPTY,
    INVALID,
    TOO_MANY_DECIMALS,
    ZERO,
    /** Nothing is owed, so there is nothing to pay. */
    NO_DUE,
    /** More than the customer owes (or more than is left on the invoice). */
    EXCEEDS_DUE,
}

sealed interface PaymentInputResult {
    data class Valid(val amountPaisa: Long) : PaymentInputResult
    data class Invalid(val error: PaymentInputError) : PaymentInputResult
}

/**
 * Checks the amount typed on the টাকা জমা screen (docs/03-database-schema.md §3.3 rule 5):
 * more than ০ and at most [limitPaisa], the most that may be paid now (the customer's due,
 * or for a payment towards one invoice, the smaller of that and what is left on the invoice).
 * `CustomerRepository.recordPayment` checks the due again inside its transaction.
 */
object PaymentInputValidator {

    fun validate(amountText: String, limitPaisa: Long): PaymentInputResult {
        val amount = when (val parsed = MoneyParser.parse(amountText)) {
            is MoneyParseResult.Success -> parsed.paisa
            is MoneyParseResult.Failure -> return invalid(
                when (parsed.error) {
                    MoneyParseError.EMPTY -> PaymentInputError.EMPTY
                    MoneyParseError.TOO_MANY_DECIMALS -> PaymentInputError.TOO_MANY_DECIMALS
                    // Anything too large to type is certainly more than the due.
                    MoneyParseError.TOO_LARGE -> if (limitPaisa <= 0) PaymentInputError.NO_DUE else PaymentInputError.EXCEEDS_DUE
                    MoneyParseError.INVALID -> PaymentInputError.INVALID
                },
            )
        }
        return when {
            limitPaisa <= 0 -> invalid(PaymentInputError.NO_DUE)
            amount == 0L -> invalid(PaymentInputError.ZERO)
            amount > limitPaisa -> invalid(PaymentInputError.EXCEEDS_DUE)
            else -> PaymentInputResult.Valid(amount)
        }
    }

    private fun invalid(error: PaymentInputError) = PaymentInputResult.Invalid(error)
}
