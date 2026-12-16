package com.chotodokan.app.domain.product

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductFormValidatorTest {

    private fun input(
        name: String = "লাল বালতি",
        sale: String = "১২০",
        cost: String = "৯০",
        unit: String = "পিস",
    ) = ProductFormInput(name, sale, cost, unit)

    private fun valid(input: ProductFormInput): ValidProduct {
        val result = ProductFormValidator.validate(input)
        assertTrue("Expected valid, got $result", result is ProductFormResult.Valid)
        return (result as ProductFormResult.Valid).product
    }

    private fun errors(input: ProductFormInput): ProductFormErrors {
        val result = ProductFormValidator.validate(input)
        assertTrue("Expected invalid, got $result", result is ProductFormResult.Invalid)
        return (result as ProductFormResult.Invalid).errors
    }

    @Test
    fun validForm_isTrimmedAndParsedToPaisa() {
        val product = valid(input(name = "  লাল বালতি  ", sale = " ১২০.৫০ ", cost = "90", unit = " ডজন "))
        assertEquals(ValidProduct("লাল বালতি", 12_050, 9_000, "ডজন"), product)
        assertFalse(product.isSaleBelowCost)
    }

    @Test
    fun prices_acceptBengaliAsciiMixedAndTakaSign() {
        assertEquals(125_000, valid(input(sale = "৳১,২৫০")).salePricePaisa)
        assertEquals(12_000, valid(input(sale = "1২0")).salePricePaisa)
        assertEquals(12_000, valid(input(sale = "১২০ টাকা")).salePricePaisa)
        assertEquals(50, valid(input(sale = ".৫")).salePricePaisa)
    }

    @Test
    fun zeroPrices_areAllowed() {
        val product = valid(input(sale = "০", cost = "0"))
        assertEquals(0, product.salePricePaisa)
        assertEquals(0, product.costPricePaisa)
    }

    @Test
    fun saleBelowCost_isAllowedButFlagged() {
        assertTrue(valid(input(sale = "৮০", cost = "৯০")).isSaleBelowCost)
        assertFalse(valid(input(sale = "৯০", cost = "৯০")).isSaleBelowCost)
    }

    @Test
    fun emptyForm_reportsEveryField() {
        assertEquals(
            ProductFormErrors(
                name = ProductFieldError.NAME_EMPTY,
                salePrice = ProductFieldError.PRICE_EMPTY,
                costPrice = ProductFieldError.PRICE_EMPTY,
                unit = ProductFieldError.UNIT_EMPTY,
            ),
            errors(ProductFormInput("  ", " ", "", " ")),
        )
    }

    @Test
    fun nameLength_isCheckedAfterTrimming() {
        valid(input(name = "ক".repeat(100)))
        valid(input(name = "  " + "ক".repeat(100) + "  "))
        assertEquals(ProductFieldError.NAME_TOO_LONG, errors(input(name = "ক".repeat(101))).name)
    }

    @Test
    fun priceErrors_mapFromMoneyParser() {
        assertEquals(ProductFieldError.PRICE_INVALID, errors(input(sale = "এক শ")).salePrice)
        assertEquals(ProductFieldError.PRICE_INVALID, errors(input(sale = "-১০")).salePrice)
        assertEquals(ProductFieldError.PRICE_INVALID, errors(input(cost = "১.২.৩")).costPrice)
        assertEquals(ProductFieldError.PRICE_TOO_MANY_DECIMALS, errors(input(sale = "১০.৫০৫")).salePrice)
        assertEquals(ProductFieldError.PRICE_TOO_LARGE, errors(input(cost = "১০০০০০০০০০০")).costPrice)
    }

    @Test
    fun oneBadField_leavesOtherFieldsWithoutError() {
        val errors = errors(input(cost = "abc"))
        assertEquals(ProductFormErrors(costPrice = ProductFieldError.PRICE_INVALID), errors)
    }
}
