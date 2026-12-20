package com.chotodokan.app.share

/** A sentence of the note under the send choices (ADR-20). */
enum class SendNote {
    /** WhatsApp will open the customer's chat with the PDF; the owner presses send there. */
    WHATSAPP_READY,

    /** The app cannot know beforehand whether the number has a WhatsApp account. */
    WHATSAPP_ACCOUNT_UNKNOWN,

    /** This phone has neither WhatsApp nor WhatsApp Business. */
    NO_WHATSAPP_APP,

    /** The number is not a mobile number, so it has no WhatsApp. */
    NOT_A_MOBILE_NUMBER,

    /** SMS carries only the totals, not the PDF. */
    SMS_TEXT_ONLY,

    /** The PDF can still go another way, through "PDF শেয়ার করুন". */
    USE_SHARE,
}

/** What the send list shows: its buttons, in order, and the note's sentences, in order. */
data class SendChoices(val apps: List<SendApp>, val notes: List<SendNote>)

/**
 * Decides the send list (ADR-20). Plain Kotlin. [installed] is what the phone has
 * ([CustomerSend.installed]); [whatsAppNumber] is null when the number cannot be on WhatsApp;
 * [smsEnabled] is the সেটিংস switch, off by default.
 */
object SendChoiceRules {

    fun choose(installed: List<SendApp>, whatsAppNumber: String?, smsEnabled: Boolean): SendChoices {
        val hasWhatsAppApp = installed.any { it != SendApp.SMS }
        val whatsApp = if (whatsAppNumber == null) emptyList() else installed.filter { it != SendApp.SMS }
        val sms = if (smsEnabled && SendApp.SMS in installed) listOf(SendApp.SMS) else emptyList()
        val notes = buildList {
            when {
                whatsAppNumber == null -> add(SendNote.NOT_A_MOBILE_NUMBER)
                !hasWhatsAppApp -> add(SendNote.NO_WHATSAPP_APP)
                else -> {
                    add(SendNote.WHATSAPP_READY)
                    add(SendNote.WHATSAPP_ACCOUNT_UNKNOWN)
                }
            }
            if (sms.isNotEmpty()) add(SendNote.SMS_TEXT_ONLY)
            if (whatsApp.isEmpty()) add(SendNote.USE_SHARE)
        }
        return SendChoices(whatsApp + sms, notes)
    }
}
