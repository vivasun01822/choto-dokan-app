package com.chotodokan.app.share

/** A sentence of the note under the send choices (ADR-20, ADR-21). */
enum class SendNote {
    /** The phone's contacts show a WhatsApp account for the number. */
    HAS_ACCOUNT,

    /** The number is saved in the contacts and WhatsApp lists no account for it. */
    NO_ACCOUNT,

    /** WhatsApp will open the customer's chat with the PDF; the owner presses send there. */
    WHATSAPP_READY,

    /** The number is not saved in the phone's contacts, so its WhatsApp account could not be looked up. */
    NOT_IN_CONTACTS,

    /** The app may not read the contacts, so the WhatsApp account could not be looked up. */
    CONTACTS_NOT_ALLOWED,

    /** This phone has neither WhatsApp nor WhatsApp Business. */
    NO_WHATSAPP_APP,

    /** The number is not a mobile number, so it has no WhatsApp. */
    NOT_A_MOBILE_NUMBER,

    /** SMS carries only the totals, not the PDF. */
    SMS_TEXT_ONLY,

    /** The PDF can still go another way, through "PDF শেয়ার করুন". */
    USE_SHARE,
}

/**
 * What the send list shows: its buttons and the note's sentences, in order. [noWhatsAppMessage]
 * also shows a short message when the list opens, as saving an invoice does, because the number
 * has no WhatsApp. [askContacts] offers a button to allow reading the contacts.
 */
data class SendChoices(
    val apps: List<SendApp>,
    val notes: List<SendNote>,
    val noWhatsAppMessage: Boolean = false,
    val askContacts: Boolean = false,
)

/**
 * Decides the send list (ADR-20, ADR-21). Plain Kotlin. [installed] is what the phone has
 * ([CustomerSend.installed]); [whatsAppNumber] is null when the number cannot be on WhatsApp;
 * [smsEnabled] is the সেটিংস switch, off by default; [account] is what the contacts say, or null
 * when it was not looked up (no WhatsApp to send with).
 */
object SendChoiceRules {

    fun choose(
        installed: List<SendApp>,
        whatsAppNumber: String?,
        smsEnabled: Boolean,
        account: WhatsAppAccountStatus? = null,
    ): SendChoices {
        val hasWhatsAppApp = installed.any { it != SendApp.SMS }
        val whatsApp = if (whatsAppNumber == null) emptyList() else installed.filter { it != SendApp.SMS }
        val sms = if (smsEnabled && SendApp.SMS in installed) listOf(SendApp.SMS) else emptyList()
        val notes = buildList {
            when {
                whatsAppNumber == null -> add(SendNote.NOT_A_MOBILE_NUMBER)
                !hasWhatsAppApp -> add(SendNote.NO_WHATSAPP_APP)
                account == WhatsAppAccountStatus.HAS_WHATSAPP -> {
                    add(SendNote.HAS_ACCOUNT)
                    add(SendNote.WHATSAPP_READY)
                }
                // The contacts can be behind (a number just saved), so WhatsApp stays offered.
                account == WhatsAppAccountStatus.NO_WHATSAPP -> add(SendNote.NO_ACCOUNT)
                account == WhatsAppAccountStatus.NOT_IN_CONTACTS -> {
                    add(SendNote.WHATSAPP_READY)
                    add(SendNote.NOT_IN_CONTACTS)
                }
                else -> {
                    add(SendNote.WHATSAPP_READY)
                    add(SendNote.CONTACTS_NOT_ALLOWED)
                }
            }
            if (sms.isNotEmpty()) add(SendNote.SMS_TEXT_ONLY)
            if (whatsApp.isEmpty() || account == WhatsAppAccountStatus.NO_WHATSAPP) add(SendNote.USE_SHARE)
        }
        val canUseWhatsApp = whatsApp.isNotEmpty()
        return SendChoices(
            apps = whatsApp + sms,
            notes = notes,
            noWhatsAppMessage = whatsAppNumber == null || (canUseWhatsApp && account == WhatsAppAccountStatus.NO_WHATSAPP),
            askContacts = canUseWhatsApp && (account == null || account == WhatsAppAccountStatus.NOT_ALLOWED),
        )
    }
}
