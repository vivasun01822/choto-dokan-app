package com.chotodokan.app.domain.settings

import com.chotodokan.app.domain.NameRules
import com.chotodokan.app.domain.PhoneNumbers

/** What the owner typed in the দোকানের তথ্য fields on সেটিংস (Milestone 11). */
data class ShopInfoInput(
    val name: String,
    val address: String,
    val phone: String,
)

/** Shop details that passed every rule. A blank field is null (the PDF then leaves it out). */
data class ValidShopInfo(
    val name: String?,
    val address: String?,
    /** ASCII digits, or null. */
    val phone: String?,
)

enum class ShopFieldError {
    NAME_TOO_LONG,
    ADDRESS_TOO_LONG,
    PHONE_INVALID,
}

data class ShopInfoErrors(
    val name: ShopFieldError? = null,
    val address: ShopFieldError? = null,
    val phone: ShopFieldError? = null,
) {
    val hasErrors: Boolean get() = name != null || address != null || phone != null
}

sealed interface ShopInfoResult {
    data class Valid(val info: ValidShopInfo) : ShopInfoResult
    data class Invalid(val errors: ShopInfoErrors) : ShopInfoResult
}

/**
 * Checks the shop details printed at the top of the invoice PDF (Milestone 11, A17). Plain Kotlin (ADR-04).
 *
 * Every field is optional: a blank name prints the app's name ("ছোট দোকান", A12), a blank
 * address or phone prints no line.
 * - name: trimmed, at most [NameRules.MAX_LENGTH] characters;
 * - address: trimmed, at most [MAX_ADDRESS_LENGTH] characters, line breaks kept;
 * - phone: Bengali or ASCII digits, spaces, dashes and a leading "+" ([PhoneNumbers.normalize]).
 * Every field is checked, so the owner sees all problems at once.
 */
object ShopInfoValidator {

    const val MAX_ADDRESS_LENGTH = 200

    fun validate(input: ShopInfoInput): ShopInfoResult {
        val name = input.name.trim()
        val address = input.address.trim()
        val phone = PhoneNumbers.normalize(input.phone)
        val errors = ShopInfoErrors(
            name = if (name.length > NameRules.MAX_LENGTH) ShopFieldError.NAME_TOO_LONG else null,
            address = if (address.length > MAX_ADDRESS_LENGTH) ShopFieldError.ADDRESS_TOO_LONG else null,
            phone = if (phone == null) ShopFieldError.PHONE_INVALID else null,
        )
        if (errors.hasErrors) return ShopInfoResult.Invalid(errors)
        return ShopInfoResult.Valid(
            ValidShopInfo(
                name = name.ifEmpty { null },
                address = address.ifEmpty { null },
                phone = phone!!.ifEmpty { null },
            ),
        )
    }
}
