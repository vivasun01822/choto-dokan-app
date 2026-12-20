package com.chotodokan.app.domain.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsAppNumberTest {

    @Test
    fun bangladeshMobile_asShopsWriteIt_getsTheCountryCode() {
        assertEquals("8801711223344", WhatsAppNumber.of("01711223344"))
        assertEquals("8801911000000", WhatsAppNumber.of("01911000000"))
    }

    @Test
    fun bangladeshMobile_withoutTheLeadingZero_getsTheCountryCode() {
        assertEquals("8801711223344", WhatsAppNumber.of("1711223344"))
    }

    @Test
    fun numberWithTheCountryCode_isKept() {
        assertEquals("8801711223344", WhatsAppNumber.of("8801711223344"))
        assertEquals("8801711223344", WhatsAppNumber.of("008801711223344"))
    }

    @Test
    fun foreignNumberWithItsOwnCountryCode_isKept() {
        assertEquals("971501234567", WhatsAppNumber.of("971501234567"))
        assertEquals("971501234567", WhatsAppNumber.of("00971501234567"))
    }

    @Test
    fun numbersWhatsAppCannotReach_giveNull() {
        assertNull(WhatsAppNumber.of(null))
        assertNull(WhatsAppNumber.of(""))
        assertNull(WhatsAppNumber.of("12345"))            // too short
        assertNull(WhatsAppNumber.of("0171122334"))       // 10 digits starting 0
        assertNull(WhatsAppNumber.of("029567890"))        // Dhaka land line
        assertNull(WhatsAppNumber.of("880171122334"))     // 880 but one digit short
        assertNull(WhatsAppNumber.of("88029567890"))      // 880 land line
        assertNull(WhatsAppNumber.of("0171-1223344"))     // not cleaned
        assertNull(WhatsAppNumber.of("1234567890123456")) // longer than any phone number
    }

    @Test
    fun jid_isTheNumberAtWhatsAppsServer() {
        assertEquals("8801711223344@s.whatsapp.net", WhatsAppNumber.jid("8801711223344"))
    }
}
