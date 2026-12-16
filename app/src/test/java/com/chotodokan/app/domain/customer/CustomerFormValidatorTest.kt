package com.chotodokan.app.domain.customer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerFormValidatorTest {

    private fun valid(name: String, phone: String = "", address: String = ""): ValidCustomer {
        val result = CustomerFormValidator.validate(CustomerFormInput(name, phone, address))
        assertTrue("Expected valid, got $result", result is CustomerFormResult.Valid)
        return (result as CustomerFormResult.Valid).customer
    }

    private fun errors(name: String, phone: String = "", address: String = ""): CustomerFormErrors {
        val result = CustomerFormValidator.validate(CustomerFormInput(name, phone, address))
        assertTrue("Expected invalid, got $result", result is CustomerFormResult.Invalid)
        return (result as CustomerFormResult.Invalid).errors
    }

    @Test
    fun nameOnly_isValid_withNullPhoneAndAddress() {
        assertEquals(ValidCustomer("রহিম মিয়া", null, null), valid("  রহিম মিয়া  ", "  ", "  "))
    }

    @Test
    fun phone_bengaliDigitsAndDashes_becomeAsciiDigits() {
        assertEquals("01711223344", valid("করিম", "০১৭১১-২২৩৩৪৪").phone)
        assertEquals("8801711223344", valid("করিম", "+880 1711 223344").phone)
    }

    @Test
    fun address_isTrimmed() {
        assertEquals("বাজার রোড, গাজীপুর", valid("করিম", address = "  বাজার রোড, গাজীপুর ").address)
    }

    @Test
    fun emptyName_isRejected() {
        assertEquals(CustomerFieldError.NAME_EMPTY, errors("   ").name)
    }

    @Test
    fun longName_isRejected_butHundredCharactersIsFine() {
        valid("ক".repeat(100))
        assertEquals(CustomerFieldError.NAME_TOO_LONG, errors("ক".repeat(101)).name)
    }

    @Test
    fun phoneWithLetters_isRejected() {
        assertEquals(CustomerFieldError.PHONE_INVALID, errors("করিম", "০১৭ক").phone)
        assertEquals(CustomerFieldError.PHONE_INVALID, errors("করিম", "1".repeat(16)).phone)
    }

    @Test
    fun longAddress_isRejected() {
        assertEquals(CustomerFieldError.ADDRESS_TOO_LONG, errors("করিম", address = "ক".repeat(201)).address)
    }

    @Test
    fun allErrors_areReportedTogether() {
        val e = errors("", "abc", "ক".repeat(300))
        assertEquals(CustomerFieldError.NAME_EMPTY, e.name)
        assertEquals(CustomerFieldError.PHONE_INVALID, e.phone)
        assertEquals(CustomerFieldError.ADDRESS_TOO_LONG, e.address)
    }
}
