package com.chotodokan.app.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How "কাস্টমারের নম্বরে পাঠান" may send (ADR-20). [SendSettingsStore] in the app, a fake in
 * screen tests.
 */
interface SendPreferences {
    /** "SMS-এ হিসাব পাঠান" is offered. Off until the owner turns it on in সেটিংস (owner, 2026-12-20). */
    val smsEnabled: StateFlow<Boolean>

    fun setSmsEnabled(on: Boolean)

    /** The app has already explained and asked once for the contacts, to look up WhatsApp (ADR-21). */
    val contactsAsked: Boolean

    fun setContactsAsked()
}

/**
 * The send settings, in their own SharedPreferences file (ADR-13). They belong to this phone,
 * so a backup does not carry them.
 */
class SendSettingsStore(context: Context) : SendPreferences {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _smsEnabled = MutableStateFlow(prefs.getBoolean(KEY_SMS, false))
    override val smsEnabled: StateFlow<Boolean> = _smsEnabled.asStateFlow()

    override fun setSmsEnabled(on: Boolean) {
        prefs.edit().putBoolean(KEY_SMS, on).apply()
        _smsEnabled.value = on
    }

    override val contactsAsked: Boolean get() = prefs.getBoolean(KEY_CONTACTS_ASKED, false)

    override fun setContactsAsked() {
        prefs.edit().putBoolean(KEY_CONTACTS_ASKED, true).apply()
    }

    private companion object {
        const val PREFS_NAME = "choto_dokan_send"
        const val KEY_SMS = "sms_enabled"
        const val KEY_CONTACTS_ASKED = "contacts_asked"
    }
}

/** Kept in memory only; for screens and tests that are given no store. */
class MemorySendPreferences(smsOn: Boolean = false) : SendPreferences {
    private val _smsEnabled = MutableStateFlow(smsOn)
    override val smsEnabled: StateFlow<Boolean> = _smsEnabled.asStateFlow()
    override fun setSmsEnabled(on: Boolean) {
        _smsEnabled.value = on
    }
    override var contactsAsked: Boolean = false
        private set
    override fun setContactsAsked() {
        contactsAsked = true
    }
}
