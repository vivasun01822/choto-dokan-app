package com.chotodokan.app.share

import com.chotodokan.app.share.SendApp.SMS
import com.chotodokan.app.share.SendApp.WHATSAPP
import com.chotodokan.app.share.SendApp.WHATSAPP_BUSINESS
import com.chotodokan.app.share.SendNote.CONTACTS_NOT_ALLOWED
import com.chotodokan.app.share.SendNote.HAS_ACCOUNT
import com.chotodokan.app.share.SendNote.NOT_A_MOBILE_NUMBER
import com.chotodokan.app.share.SendNote.NOT_IN_CONTACTS
import com.chotodokan.app.share.SendNote.NO_ACCOUNT
import com.chotodokan.app.share.SendNote.NO_WHATSAPP_APP
import com.chotodokan.app.share.SendNote.SMS_TEXT_ONLY
import com.chotodokan.app.share.SendNote.USE_SHARE
import com.chotodokan.app.share.SendNote.WHATSAPP_READY
import com.chotodokan.app.share.WhatsAppAccountStatus.HAS_WHATSAPP
import com.chotodokan.app.share.WhatsAppAccountStatus.NOT_ALLOWED
import com.chotodokan.app.share.WhatsAppAccountStatus.NO_WHATSAPP
import org.junit.Assert.assertEquals
import org.junit.Test

class SendChoiceRulesTest {

    private val mobile = "8801711000000"

    @Test
    fun accountFound_offersWhatsApp_andSaysTheNumberHasIt() {
        assertEquals(
            SendChoices(listOf(WHATSAPP), listOf(HAS_ACCOUNT, WHATSAPP_READY)),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), mobile, smsEnabled = false, account = HAS_WHATSAPP),
        )
    }

    @Test
    fun savedNumberWithoutAccount_showsTheMessage_butKeepsWhatsAppToTry() {
        assertEquals(
            SendChoices(listOf(WHATSAPP), listOf(NO_ACCOUNT, USE_SHARE), noWhatsAppMessage = true),
            SendChoiceRules.choose(listOf(WHATSAPP), mobile, smsEnabled = false, account = NO_WHATSAPP),
        )
        assertEquals(
            SendChoices(listOf(WHATSAPP, SMS), listOf(NO_ACCOUNT, SMS_TEXT_ONLY, USE_SHARE), noWhatsAppMessage = true),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), mobile, smsEnabled = true, account = NO_WHATSAPP),
        )
    }

    @Test
    fun notInContacts_orNotAllowed_saysItCouldNotBeLookedUp() {
        assertEquals(
            SendChoices(listOf(WHATSAPP), listOf(WHATSAPP_READY, NOT_IN_CONTACTS)),
            SendChoiceRules.choose(listOf(WHATSAPP), mobile, smsEnabled = false, account = WhatsAppAccountStatus.NOT_IN_CONTACTS),
        )
        assertEquals(
            SendChoices(listOf(WHATSAPP), listOf(WHATSAPP_READY, CONTACTS_NOT_ALLOWED), askContacts = true),
            SendChoiceRules.choose(listOf(WHATSAPP), mobile, smsEnabled = false, account = NOT_ALLOWED),
        )
    }

    @Test
    fun smsSwitchedOn_addsSms_withItsNote() {
        assertEquals(
            SendChoices(listOf(WHATSAPP, WHATSAPP_BUSINESS, SMS), listOf(HAS_ACCOUNT, WHATSAPP_READY, SMS_TEXT_ONLY)),
            SendChoiceRules.choose(listOf(WHATSAPP, WHATSAPP_BUSINESS, SMS), mobile, smsEnabled = true, account = HAS_WHATSAPP),
        )
    }

    @Test
    fun noWhatsAppOnThePhone_saysSo_andPointsToShare_withoutLookingUp() {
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
    fun notAMobileNumber_saysItHasNoWhatsApp_withTheMessage() {
        assertEquals(
            SendChoices(emptyList(), listOf(NOT_A_MOBILE_NUMBER, USE_SHARE), noWhatsAppMessage = true),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), null, smsEnabled = false),
        )
        assertEquals(
            SendChoices(listOf(SMS), listOf(NOT_A_MOBILE_NUMBER, SMS_TEXT_ONLY, USE_SHARE), noWhatsAppMessage = true),
            SendChoiceRules.choose(listOf(WHATSAPP, SMS), null, smsEnabled = true),
        )
    }
}
