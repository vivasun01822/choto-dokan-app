package com.chotodokan.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNumbersTest {

    @Test
    fun banglaDigitsAndSeparators_becomeAsciiDigits() {
        assertEquals("01711223344", PhoneNumbers.normalize("০১৭১১-২২৩৩৪৪"))
        assertEquals("01711223344", PhoneNumbers.normalize(" 01711 223 344 "))
        assertEquals("8801711223344", PhoneNumbers.normalize("+880 (1711) 223344"))
    }

    @Test
    fun blank_isEmpty() {
        assertEquals("", PhoneNumbers.normalize(null))
        assertEquals("", PhoneNumbers.normalize("   "))
    }

    @Test
    fun letters_areInvalid() {
        assertNull(PhoneNumbers.normalize("0171abc"))
        assertNull(PhoneNumbers.normalize("+"))
    }

    @Test
    fun tooLong_isInvalid() {
        assertEquals("123456789012345", PhoneNumbers.normalize("123456789012345"))
        assertNull(PhoneNumbers.normalize("1234567890123456"))
    }
}
