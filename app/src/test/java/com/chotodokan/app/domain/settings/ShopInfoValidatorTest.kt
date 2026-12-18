package com.chotodokan.app.domain.settings

import com.chotodokan.app.domain.NameRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The দোকানের তথ্য fields on সেটিংস (M11, A17). */
class ShopInfoValidatorTest {

    private fun valid(name: String = "", address: String = "", phone: String = ""): ValidShopInfo {
        val result = ShopInfoValidator.validate(ShopInfoInput(name, address, phone))
        assertTrue("Expected valid, got $result", result is ShopInfoResult.Valid)
        return (result as ShopInfoResult.Valid).info
    }

    private fun errors(name: String = "", address: String = "", phone: String = ""): ShopInfoErrors {
        val result = ShopInfoValidator.validate(ShopInfoInput(name, address, phone))
        assertTrue("Expected invalid, got $result", result is ShopInfoResult.Invalid)
        return (result as ShopInfoResult.Invalid).errors
    }

    @Test
    fun everythingBlank_isValid_andSavesNothing() {
        assertEquals(ValidShopInfo(null, null, null), valid("   ", "\n  ", " "))
    }

    @Test
    fun allFields_areTrimmed_andThePhoneBecomesAsciiDigits() {
        assertEquals(
            ValidShopInfo("রহমান প্লাস্টিক", "স্টেশন রোড, গাজীপুর", "01711223344"),
            valid("  রহমান প্লাস্টিক ", " স্টেশন রোড, গাজীপুর  ", "০১৭১১-২২৩৩৪৪"),
        )
    }

    @Test
    fun nameAlone_isValid() {
        val info = valid(name = "Rahman Plastic")
        assertEquals("Rahman Plastic", info.name)
        assertNull(info.address)
        assertNull(info.phone)
    }

    @Test
    fun addressKeepsItsLineBreaks() {
        assertEquals("১২ স্টেশন রোড\nগাজীপুর", valid(address = "১২ স্টেশন রোড\nগাজীপুর\n").address)
    }

    @Test
    fun internationalPhone_isAccepted() {
        assertEquals("8801711223344", valid(phone = "+880 1711 223344").phone)
    }

    @Test
    fun nameAtTheLimit_isValid_andOneMoreIsRejected() {
        assertEquals(NameRules.MAX_LENGTH, valid(name = "ক".repeat(NameRules.MAX_LENGTH)).name!!.length)
        assertEquals(ShopFieldError.NAME_TOO_LONG, errors(name = "ক".repeat(NameRules.MAX_LENGTH + 1)).name)
    }

    @Test
    fun addressAtTheLimit_isValid_andOneMoreIsRejected() {
        val max = ShopInfoValidator.MAX_ADDRESS_LENGTH
        assertEquals(max, valid(address = "ক".repeat(max)).address!!.length)
        assertEquals(ShopFieldError.ADDRESS_TOO_LONG, errors(address = "ক".repeat(max + 1)).address)
    }

    @Test
    fun notAPhoneNumber_isRejected() {
        assertEquals(ShopFieldError.PHONE_INVALID, errors(phone = "call me").phone)
        assertEquals(ShopFieldError.PHONE_INVALID, errors(phone = "1".repeat(16)).phone)
    }

    @Test
    fun everyProblem_isReportedAtOnce() {
        val all = errors(
            name = "ক".repeat(NameRules.MAX_LENGTH + 1),
            address = "ক".repeat(ShopInfoValidator.MAX_ADDRESS_LENGTH + 1),
            phone = "abc",
        )
        assertEquals(ShopInfoErrors(ShopFieldError.NAME_TOO_LONG, ShopFieldError.ADDRESS_TOO_LONG, ShopFieldError.PHONE_INVALID), all)
    }
}
