package com.chotodokan.app.share

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** What the phone's contacts say about a number's WhatsApp account (ADR-21). */
enum class WhatsAppAccountStatus {
    /** A contact with this number has a WhatsApp (or WhatsApp Business) account. */
    HAS_WHATSAPP,

    /** The number is saved in the phone's contacts, and WhatsApp lists no account for it. */
    NO_WHATSAPP,

    /** The number is not saved in the phone's contacts, so WhatsApp has nothing to say about it. */
    NOT_IN_CONTACTS,

    /** The owner has not allowed the app to read the contacts. */
    NOT_ALLOWED,
}

/** Looks up a number's WhatsApp account. [ContactsWhatsAppChecker] in the app, a fake in tests. */
fun interface WhatsAppAccountChecker {
    /** [phone] as saved for the customer; [jid] as WhatsApp names the chat. Blocking: call off the main thread. */
    fun check(phone: String, jid: String): WhatsAppAccountStatus
}

/**
 * WhatsApp gives other apps no way to ask whether a number has an account. What it does do is
 * add a row to the phone's contacts for every saved contact that has one, with the mimetype
 * `vnd.android.cursor.item/vnd.com.whatsapp.profile` (`…w4b.profile` for WhatsApp Business) and
 * the chat id ("8801711000000@s.whatsapp.net") in `data1`. So:
 * - such a row for the chat id: the number has WhatsApp;
 * - the number is saved in the contacts but has no such row: WhatsApp lists no account for it;
 * - the number is not saved: nothing can be told.
 * Needs READ_CONTACTS (ADR-21). Only reads; nothing is written, kept or sent.
 */
class ContactsWhatsAppChecker(
    private val context: Context,
    private val resolver: ContentResolver = context.contentResolver,
) : WhatsAppAccountChecker {

    override fun check(phone: String, jid: String): WhatsAppAccountStatus {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return WhatsAppAccountStatus.NOT_ALLOWED
        }
        return try {
            when {
                hasWhatsAppRow(jid) -> WhatsAppAccountStatus.HAS_WHATSAPP
                isSaved(phone) -> WhatsAppAccountStatus.NO_WHATSAPP
                else -> WhatsAppAccountStatus.NOT_IN_CONTACTS
            }
        } catch (e: SecurityException) {
            WhatsAppAccountStatus.NOT_ALLOWED
        } catch (e: RuntimeException) {
            // A contacts app that misbehaves must never stop the sending; say nothing is known.
            WhatsAppAccountStatus.NOT_IN_CONTACTS
        }
    }

    private fun hasWhatsAppRow(jid: String): Boolean = resolver.query(
        ContactsContract.Data.CONTENT_URI,
        arrayOf(ContactsContract.Data._ID),
        "${ContactsContract.Data.MIMETYPE} LIKE ? AND ${ContactsContract.Data.DATA1} = ?",
        arrayOf(WHATSAPP_MIMETYPE_PREFIX, jid),
        null,
    )?.use { it.count > 0 } ?: false

    private fun isSaved(phone: String): Boolean {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phone))
        return resolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
            ?.use { it.count > 0 } ?: false
    }

    companion object {
        /** Matches WhatsApp's and WhatsApp Business's contact rows (profile, voice call, video call). */
        const val WHATSAPP_MIMETYPE_PREFIX = "vnd.android.cursor.item/vnd.com.whatsapp%"
    }
}
