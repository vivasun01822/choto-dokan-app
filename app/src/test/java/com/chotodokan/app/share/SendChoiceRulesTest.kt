package com.chotodokan.app.share

import com.chotodokan.app.share.SendApp.SMS
import com.chotodokan.app.share.SendApp.WHATSAPP
import com.chotodokan.app.share.SendApp.WHATSAPP_BUSINESS
import com.chotodokan.app.share.SendNote.NOT_A_MOBILE_NUMBER
import com.chotodokan.app.share.SendNote.NO_WHATSAPP_APP
import com.chotodokan.app.share.SendNote.SMS_TEXT_ONLY
import com.chotodokan.app.share.SendNote.USE_SHARE
import com.chotodokan.app.share.SendNote.WHATSAPP_ACCOUNT_UNKNOWN
import com.chotodokan.app.share.SendNote.WHATSAPP_READY
import org.junit.Assert.assertEquals
import org.junit.Test

class SendChoiceRulesTest {

    private val mobile = "8801711000000"

    @Test
    fun whatsApp_withSmsOff_offersOnlyWhatsApp_andSaysTheAccountCannotBeChecked() {
        assertEquals(
            SendChoices(listOf(WHATSAPP), listOf(WHATSAPP_READY, WHATSAPP_ACCOUNT_UNKNOWN)),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), mobile, smsEnabled = false),
        )
    }

    @Test
    fun smsSwitchedOn_addsSms_withItsNote() {
        assertEquals(
            SendChoices(listOf(WHATSAPP, WHATSAPP_BUSINESS, SMS), listOf(WHATSAPP_READY, WHATSAPP_ACCOUNT_UNKNOWN, SMS_TEXT_ONLY)),
            SendChoiceRules.choose(listOf(WHATSAPP, WHATSAPP_BUSINESS, SMS), mobile, smsEnabled = true),
        )
    }

    @Test
    fun noWhatsAppOnThePhone_saysSo_andPointsToShare() {
        assertEquals(
            SendChoices(emptyList(), listOf(NO_WHATSAPP_APP, USE_SHARE)),
            SendChoiceRules.choose(listOf(SMS), mobile, smsEnabled = false),
        )
        assertEquals(
            SendChoices(listOf(SMS), listOf(NO_WHATSAPP_APP, SMS_TEXT_ONLY, USE_SHARE)),
            SendChoiceRules.choose(listOf(SMS), mobile, smsEnabled = true),
        )
    }

    @Test
    fun notAMobileNumber_saysItHasNoWhatsApp_evenWithWhatsAppInstalled() {
        assertEquals(
            SendChoices(emptyList(), listOf(NOT_A_MOBILE_NUMBER, USE_SHARE)),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), null, smsEnabled = false),
        )
        assertEquals(
            SendChoices(listOf(SMS), listOf(NOT_A_MOBILE_NUMBER, SMS_TEXT_ONLY, USE_SHARE)),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), null, smsEnabled = true),
        )
    }

    @Test
    fun smsOn_butNoMessagesApp_offersNoSms() {
        assertEquals(
            SendChoices(listOf(WHATSAPP), listOf(WHATSAPP_READY, WHATSAPP_ACCOUNT_UNKNOWN)),
            SendChoiceRules.choose(listOf(WHATSAPP), mobile, smsEnabled = true),
        )
    }
}
