package com.chotodokan.app.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun lastBackup_isNullUntilSaved() = runTest(dispatcher) {
        assertNull(SettingsStore(context, dispatcher).lastBackupAt())

        assertTrue(SettingsStore(context, dispatcher).setLastBackupAt(1_765_000_000_000L))

        assertEquals(1_765_000_000_000L, SettingsStore(context, dispatcher).lastBackupAt())
    }

    @Test
    fun restoreNotice_isGivenOnceThenForgotten() {
        assertNull(SettingsStore(context, dispatcher).takeRestoreNotice())
        assertTrue(SettingsStore(context, dispatcher).setRestoreNotice(RestoreNotice.ROLLED_BACK))

        // The restarted app reads it with a new instance.
        val restarted = SettingsStore(context, dispatcher)
        assertEquals(RestoreNotice.ROLLED_BACK, restarted.takeRestoreNotice())
        assertNull(restarted.takeRestoreNotice())
        assertNull(SettingsStore(context, dispatcher).takeRestoreNotice())
    }

    @Test
    fun pdfSettings_areTheDefaultsUntilSaved_thenKept_andCanGoBackToTheAppsOwnClosingLine() = runTest(dispatcher) {
        assertEquals(PdfSettings(), SettingsStore(context, dispatcher).pdfSettings())

        val chosen = PdfSettings(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = false, closingNote = "")
        assertTrue(SettingsStore(context, dispatcher).setPdfSettings(chosen))
        assertEquals(chosen, SettingsStore(context, dispatcher).pdfSettings())   // "" = no closing line, kept apart from null

        assertTrue(SettingsStore(context, dispatcher).setPdfSettings(PdfSettings(closingNote = null)))
        assertEquals(PdfSettings(), SettingsStore(context, dispatcher).pdfSettings())
    }
}
