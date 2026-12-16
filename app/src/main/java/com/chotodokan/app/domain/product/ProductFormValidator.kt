package com.chotodokan.app.domain.product

import com.chotodokan.app.domain.NameRules
import com.chotodokan.app.domain.money.MoneyParseError
import com.chotodokan.app.domain.money.MoneyParseResult
import com.chotodokan.app.domain.money.MoneyParser

/** What the user typed on the product form. Prices are raw text (Bengali or ASCII digits). */
data class ProductFormInput(
    val name: String,
    val salePriceText: String,
    val costPriceText: String,
    val unit: String,
)

/** A form that passed every rule, ready to save. */
data class ValidProduct(
    val name: String,
    val salePricePaisa: Long,
    val costPricePaisa: Long,
    val unit: String,
) {
    /** Selling below cost is allowed (bargaining, clearance) but the form shows a warning. */
    val isSaleBelowCost: Boolean get() = salePricePaisa < costPricePaisa
}

/** Why one field was rejected. Each maps to one Bengali message in the ViewModel. */
enum class ProductFieldError {
    NAME_EMPTY,
    NAME_TOO_LONG,
    PRICE_EMPTY,
    PRICE_INVALID,
    PRICE_TOO_MANY_DECIMALS,
    PRICE_TOO_LARGE,
    UNIT_EMPTY,
}

/** Errors per field; null means the field is fine. */
data class ProductFormErrors(
    val name: ProductFieldError? = null,
    val salePrice: ProductFieldError? = null,
    val costPrice: ProductFieldError? = null,
    val unit: ProductFieldError? = null,
) {
    val hasErrors: Boolean get() = name != null || salePrice != null || costPrice != null || unit != null
}

sealed interface ProductFormResult {
    data class Valid(val product: ValidProduct) : ProductFormResult
    data class Invalid(val errors: ProductFormErrors) : ProductFormResult
}

/**
 * Checks the product form (Milestone 3). Plain Kotlin, no Android imports (ADR-04).
 *
 * Rules (docs/03-database-schema.md §3.2, docs/01-requirements.md A10):
 * - name: trimmed, 1 to [NameRules.MAX_LENGTH] characters;
 * - sale price and cost price: both required, 0 or more, read by [MoneyParser]
 *   (Bengali or ASCII digits, up to two decimals);
 * - unit: not blank.
 * Every field is checked, so the user sees all problems at once.
 */
object ProductFormValidator {

    fun validate(input: ProductFormInput): ProductFormResult {
        val name = input.name.trim()
        val unit = input.unit.trim()
        val sale = parsePrice(input.salePriceText)
        val cost = parsePrice(input.costPriceText)

        val errors = ProductFormErrors(
            name = when {
                name.isEmpty() -> ProductFieldError.NAME_EMPTY
                name.length > NameRules.MAX_LENGTH -> ProductFieldError.NAME_TOO_LONG
                else -> null
            },
            salePrice = sale.error,
            costPrice = cost.error,
            unit = if (unit.isEmpty()) ProductFieldError.UNIT_EMPTY else null,
        )
        if (errors.hasErrors) return ProductFormResult.Invalid(errors)
        return ProductFormResult.Valid(
            ValidProduct(
                name = name,
                salePricePaisa = sale.paisa!!,
                costPricePaisa = cost.paisa!!,
                unit = unit,
            ),
        )
    }

    private class Price(val paisa: Long?, val error: ProductFieldError?)

    private fun parsePrice(text: String): Price = when (val result = MoneyParser.parse(text)) {
        is MoneyParseResult.Success -> Price(result.paisa, null)
        is MoneyParseResult.Failure -> Price(
            null,
            when (result.error) {
                MoneyParseError.EMPTY -> ProductFieldError.PRICE_EMPTY
                MoneyParseError.INVALID -> ProductFieldError.PRICE_INVALID
                MoneyParseError.TOO_MANY_DECIMALS -> ProductFieldError.PRICE_TOO_MANY_DECIMALS
                MoneyParseError.TOO_LARGE -> ProductFieldError.PRICE_TOO_LARGE
            },
        )
    }
}
