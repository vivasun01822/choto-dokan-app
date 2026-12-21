package com.chotodokan.app.share

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The WhatsApp account look-up (ADR-21) against a stand-in contacts provider. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ContactsWhatsAppCheckerTest {

    /** Stand-in for the phone's contacts: answers the two look-ups the checker makes. */
    class FakeContacts : ContentProvider() {
        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            queries += "$uri | $selection | ${args?.toList()}"
            val cursor = MatrixCursor(arrayOf("_id"))
            val found = when {
                uri.toString().startsWith(ContactsContract.Data.CONTENT_URI.toString()) ->
                    args?.get(0) == ContactsWhatsAppChecker.WHATSAPP_MIMETYPE_PREFIX && args[1] in whatsAppJids
                uri.toString().startsWith(ContactsContract.PhoneLookup.CONTENT_FILTER_URI.toString()) ->
                    uri.lastPathSegment in savedNumbers
                else -> false
            }
            if (found) cursor.addRow(arrayOf(1L))
            if (failWith != null) throw failWith!!
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

        companion object {
            val whatsAppJids = mutableSetOf<String>()
            val savedNumbers = mutableSetOf<String>()
            val queries = mutableListOf<String>()
            var failWith: RuntimeException? = null
        }
    }

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val checker = ContactsWhatsAppChecker(app)
    private val jid = "8801711000000@s.whatsapp.net"

    @Before
    fun setUp() {
        FakeContacts.whatsAppJids.clear()
        FakeContacts.savedNumbers.clear()
        FakeContacts.queries.clear()
        FakeContacts.failWith = null
        Robolectric.setupContentProvider(FakeContacts::class.java, ContactsContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
    }

    @Test
    fun whatsAppRowForTheChat_meansTheNumberHasWhatsApp() {
        FakeContacts.whatsAppJids += jid
        FakeContacts.savedNumbers += "01711000000"
        assertEquals(WhatsAppAccountStatus.HAS_WHATSAPP, checker.check("01711000000", jid))
        assertEquals(
            "${ContactsContract.Data.CONTENT_URI} | mimetype LIKE ? AND data1 = ? | " +
                "[vnd.android.cursor.item/vnd.com.whatsapp%, $jid]",
            FakeContacts.queries.first(),
        )
    }

    @Test
    fun savedNumberWithoutWhatsAppRow_meansNoAccount() {
        FakeContacts.savedNumbers += "01711000000"
        assertEquals(WhatsAppAccountStatus.NO_WHATSAPP, checker.check("01711000000", jid))
    }

    @Test
    fun numberNotSaved_cannotBeTold() {
        assertEquals(WhatsAppAccountStatus.NOT_IN_CONTACTS, checker.check("01711000000", jid))
    }

    @Test
    fun withoutThePermission_nothingIsRead() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        FakeContacts.whatsAppJids += jid
        assertEquals(WhatsAppAccountStatus.NOT_ALLOWED, checker.check("01711000000", jid))
        assertEquals(emptyList<String>(), FakeContacts.queries)
    }

    @Test
    fun aMisbehavingContactsApp_neverStopsTheSending() {
        FakeContacts.failWith = SecurityException("no")
        assertEquals(WhatsAppAccountStatus.NOT_ALLOWED, checker.check("01711000000", jid))
        FakeContacts.failWith = IllegalStateException("broken")
        assertEquals(WhatsAppAccountStatus.NOT_IN_CONTACTS, checker.check("01711000000", jid))
    }
}
