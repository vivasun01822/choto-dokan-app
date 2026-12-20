package com.chotodokan.app.share

import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** The apps that can carry an invoice to the customer's own number (ADR-20). */
enum class SendApp(val packageName: String?) {
    /** The PDF, straight into the customer's WhatsApp chat. */
    WHATSAPP("com.whatsapp"),

    /** The same through WhatsApp Business, which many shops use instead. */
    WHATSAPP_BUSINESS("com.whatsapp.w4b"),

    /** A short text (SMS cannot carry a file), in the phone's own messages app. */
    SMS(null),
}

/**
 * Builds the intents that hand an invoice to WhatsApp or the messages app, and finds out which
 * of them this phone has. Nothing is sent by the app itself: WhatsApp and the messages app open
 * with the customer and the invoice filled in, and the owner presses their Send button.
 */
object CustomerSend {

    const val PDF_MIME_TYPE = "application/pdf"

    /**
     * WhatsApp's "jid" extra opens the chat with that number directly, with the PDF attached.
     * WhatsApp versions that ignore it show their own contact list instead, so the owner can
     * still pick the customer there.
     */
    const val EXTRA_WHATSAPP_JID = "jid"

    /** The body of an `smsto:` message, read by every messages app. */
    const val EXTRA_SMS_BODY = "sms_body"

    /** The PDF for [app] (WhatsApp or WhatsApp Business), for the chat [jid]. */
    fun whatsApp(app: SendApp, pdf: Uri, title: String, jid: String): Intent {
        require(app != SendApp.SMS) { "SMS cannot carry the PDF" }
        return Intent(Intent.ACTION_SEND)
            .setType(PDF_MIME_TYPE)
            .setPackage(app.packageName)
            .putExtra(Intent.EXTRA_STREAM, pdf)
            .putExtra(Intent.EXTRA_TEXT, title)
            .putExtra(EXTRA_WHATSAPP_JID, jid)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri(title, pdf) }
    }

    /** The phone's messages app, addressed to [phone], with [body] typed in. */
    fun sms(phone: String, body: String): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", phone, null))
            .putExtra(EXTRA_SMS_BODY, body)

    /**
     * The apps on this phone that can send to [phone]: WhatsApp or WhatsApp Business when it is
     * installed, SMS when a messages app is. Android 11+ answers only for the apps the
     * manifest's `<queries>` names. Whether WhatsApp can reach the number is the caller's check
     * ([com.chotodokan.app.domain.share.WhatsAppNumber]).
     */
    fun installed(packageManager: PackageManager, phone: String): List<SendApp> =
        SendApp.entries.filter { app ->
            val probe = when (app) {
                SendApp.SMS -> sms(phone, "")
                else -> Intent(Intent.ACTION_SEND).setType(PDF_MIME_TYPE).setPackage(app.packageName)
            }
            probe.resolveActivity(packageManager) != null
        }
}
