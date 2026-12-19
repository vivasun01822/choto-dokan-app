package com.chotodokan.app

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.RadioButton
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.domain.pdf.PdfPaperSize
import com.chotodokan.app.domain.pdf.PdfSettings
import com.chotodokan.app.pdf.InvoicePdfContent
import com.chotodokan.app.pdf.InvoicePdfExporter
import com.chotodokan.app.testutil.resetFileProviderCache
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * ইনভয়েস PDF through the real screens (M11): opened from সেটিংস, the choices saved and used, the
 * sample made with the choices on screen. The drawing is a fake (Robolectric has no PDF engine);
 * the real A5 PDF is checked on the CI emulators.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class PdfSettingsFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private val rendered = mutableListOf<InvoicePdfContent>()

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        resetFileProviderCache()
        container.samplePdfMaker = InvoicePdfExporter(
            context,
            container.invoiceRepository,
            container.settingsStore,
            render = { content, out -> rendered += content; out.write("%PDF-1.4 fake".toByteArray()); 1 },
        )
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun choices_startAsTheDefaults_areSaved_andShownAgain() {
        val activity = openPdfSettings()
        assertTrue(activity.findViewById<RadioButton>(R.id.paperA4).isChecked)
        assertTrue(activity.switch(R.id.customerPhoneSwitch).isChecked)
        assertTrue(activity.switch(R.id.paymentLinesSwitch).isChecked)
        assertEquals("কেনাকাটার জন্য ধন্যবাদ", activity.text(R.id.closingNoteInput))

        activity.findViewById<RadioButton>(R.id.paperA5).performClick()
        activity.switch(R.id.customerPhoneSwitch).performClick()
        activity.findViewById<TextInputEditText>(R.id.closingNoteInput).setText("আবার আসবেন")
        idle()
        activity.findViewById<View>(R.id.saveButton).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.settingsFragment }

        assertEquals("ইনভয়েস PDF-এর সেটিং সংরক্ষণ হয়েছে", ShadowToast.getTextOfLatestToast())
        assertEquals(
            PdfSettings(PdfPaperSize.A5, showCustomerPhone = false, showPaymentLines = true, closingNote = "আবার আসবেন"),
            container.settingsStore.pdfSettings(),
        )

        activity.findViewById<View>(R.id.pdfSettingsButton).performClick()
        idle()
        assertTrue(activity.findViewById<RadioButton>(R.id.paperA5).isChecked)
        assertFalse(activity.switch(R.id.customerPhoneSwitch).isChecked)
        assertEquals("আবার আসবেন", activity.text(R.id.closingNoteInput))
    }

    @Test
    fun leavingWithoutSaving_changesNothing() {
        val activity = openPdfSettings()
        activity.switch(R.id.paymentLinesSwitch).performClick()
        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertEquals(R.id.settingsFragment, activity.navController().currentDestination?.id)
        assertEquals(PdfSettings(), container.settingsStore.pdfSettings())
    }

    @Test
    fun sample_isMadeWithTheChoicesOnScreen_andNothingIsSaved() {
        val activity = openPdfSettings()
        activity.findViewById<RadioButton>(R.id.paperA5).performClick()
        activity.switch(R.id.paymentLinesSwitch).performClick()
        activity.findViewById<TextInputEditText>(R.id.closingNoteInput).setText("")
        idle()

        activity.findViewById<View>(R.id.sampleButton).performClick()
        waitUntil { rendered.isNotEmpty() && activity.findViewById<Button>(R.id.sampleButton).isEnabled }

        val sample = rendered.single()
        assertEquals(PdfPaperSize.A5, sample.paperSize)
        assertEquals(3, sample.totals.size)
        assertEquals(null, sample.closingLine)
        assertEquals(PdfSettings(), container.settingsStore.pdfSettings())
        // Robolectric has no print service; on the emulators the print preview opens.
        assertEquals(R.id.pdfSettingsFragment, activity.navController().currentDestination?.id)
    }

    private fun openPdfSettings(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        activity.findViewById<View>(R.id.settingsButton).performClick()
        idle()
        activity.findViewById<View>(R.id.pdfSettingsButton).performClick()
        idle()
        assertEquals(R.id.pdfSettingsFragment, activity.navController().currentDestination?.id)
        return activity
    }

    private fun MainActivity.switch(id: Int): MaterialSwitch = findViewById(id)

    private fun MainActivity.text(id: Int): String = findViewById<TextInputEditText>(id).text.toString()

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
