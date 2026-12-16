package com.chotodokan.app.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dispatcher = StandardTestDispatcher()

    @Test
    fun loggedOut_byDefault() {
        assertFalse(SettingsStore(context, dispatcher).isLoggedIn())
    }

    @Test
    fun session_isVisibleToANewInstance() = runTest(dispatcher) {
        assertTrue(SettingsStore(context, dispatcher).setLoggedIn(true))

        // A new instance reads the same file, like the app after a restart.
        assertTrue(SettingsStore(context, dispatcher).isLoggedIn())
    }

    @Test
    fun logout_clearsSession() = runTest(dispatcher) {
        val store = SettingsStore(context, dispatcher)
        store.setLoggedIn(true)

        assertTrue(store.setLoggedIn(false))

        assertFalse(SettingsStore(context, dispatcher).isLoggedIn())
    }
}
