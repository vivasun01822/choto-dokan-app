package com.chotodokan.app.domain.customer

import com.chotodokan.app.domain.NameRules
import com.chotodokan.app.domain.PhoneNumbers

/** What the user typed on the customer form. */
data class CustomerFormInput(
    val name: String,
    val phone: String,
    val address: String,
)

/** A form that passed every rule, ready to save. [phone] and [address] are null when left blank. */
data class ValidCustomer(
    val name: String,
    /** ASCII digits, or null. */
    val phone: String?,
    val address: String?,
)

enum class CustomerFieldError {
    NAME_EMPTY,
    NAME_TOO_LONG,
    PHONE_INVALID,
    ADDRESS_TOO_LONG,
}

data class CustomerFormErrors(
    val name: CustomerFieldError? = null,
    val phone: CustomerFieldError? = null,
    val address: CustomerFieldError? = null,
) {
    val hasErrors: Boolean get() = name != null || phone != null || address != null
}

sealed interface CustomerFormResult {
    data class Valid(val customer: ValidCustomer) : CustomerFormResult
    data class Invalid(val errors: CustomerFormErrors) : CustomerFormResult
}

/**
 * Checks the customer form (Milestone 4). Plain Kotlin (ADR-04).
 *
 * - name: trimmed, 1 to [NameRules.MAX_LENGTH] characters;
 * - phone: optional; Bengali or ASCII digits, spaces, dashes and a leading "+" are accepted
 *   ([PhoneNumbers.normalize]);
 * - address: optional, at most [MAX_ADDRESS_LENGTH] characters.
 * Every field is checked, so the user sees all problems at once.
 */
object CustomerFormValidator {

    const val MAX_ADDRESS_LENGTH = 200

    fun validate(input: CustomerFormInput): CustomerFormResult {
        val name = input.name.trim()
        val phone = PhoneNumbers.normalize(input.phone)
        val address = input.address.trim()
        val errors = CustomerFormErrors(
            name = when {
                name.isEmpty() -> CustomerFieldError.NAME_EMPTY
                name.length > NameRules.MAX_LENGTH -> CustomerFieldError.NAME_TOO_LONG
                else -> null
            },
            phone = if (phone == null) CustomerFieldError.PHONE_INVALID else null,
            address = if (address.length > MAX_ADDRESS_LENGTH) CustomerFieldError.ADDRESS_TOO_LONG else null,
        )
        if (errors.hasErrors) return CustomerFormResult.Invalid(errors)
        return CustomerFormResult.Valid(
            ValidCustomer(
                name = name,
                phone = phone!!.ifEmpty { null },
                address = address.ifEmpty { null },
            ),
        )
    }
}
