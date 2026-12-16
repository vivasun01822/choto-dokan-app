package com.chotodokan.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.Button
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.value
import com.chotodokan.app.pdf.InvoicePdfExporter
import com.chotodokan.app.pdf.InvoicePdfMaker
import com.chotodokan.app.pdf.PdfError
import com.chotodokan.app.pdf.PdfResult
import com.chotodokan.app.testutil.resetFileProviderCache
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Milestone 6 on the JVM, API 26 and 35: "PDF শেয়ার করুন" and "প্রিন্ট করুন" on ইনভয়েস বিস্তারিত.
 * The PDF drawing itself is replaced by a fake (Robolectric has no PDF engine); the real
 * renderer, the share sheet and the print screen are checked on the CI emulators.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class InvoicePdfFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null
    private var made = 0

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        resetFileProviderCache()
        container.invoicePdfMaker = InvoicePdfExporter(
            context,
            container.invoiceRepository,
            container.settingsStore,
            render = { _, out -> made++; out.write("%PDF-1.4 fake".toByteArray()); 1 },
        )
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun share_opensTheShareSheet_withThePdfReadableByTheChosenApp() {
        val year = java.time.LocalDate.now().year
        sale(addCustomer("রহিম"))
        val activity = openOnlyInvoice()

        activity.click(R.id.shareButton)
        waitUntil { shadowOf(activity).peekNextStartedActivity() != null }

        val chooser = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertEquals("ইনভয়েস পাঠান", chooser.getCharSequenceExtra(Intent.EXTRA_TITLE).toString())
        @Suppress("DEPRECATION")
        val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("application/pdf", send.type)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content://com.chotodokan.app.fileprovider/invoices/invoice-$year-0001.pdf", uri.toString())
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        assertEquals("ইনভয়েস ${bangla("$year-0001")}", send.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(1, made)

        // The app's own FileProvider serves the file to the chosen app.
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertTrue(String(bytes).startsWith("%PDF"))
    }

    @Test
    fun cancelledInvoice_canStillBeSharedAndPrinted() {
        val invoiceId = sale(addCustomer("করিম"))
        runBlocking { container.invoiceRepository.cancelInvoice(invoiceId, "ভুল").value() }
        val activity = openOnlyInvoice()
        waitUntil { activity.findViewById<View>(R.id.cancelledBox).visibility == View.VISIBLE }
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.shareButton).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.printButton).visibility)
    }

    @Test
    fun print_makesThePdf_withoutCrashing() {
        sale(null)
        val activity = openOnlyInvoice()
        activity.click(R.id.printButton)
        waitUntil { made == 1 && activity.findViewById<Button>(R.id.printButton).isEnabled }
        // Robolectric has no print service; on the emulators the print screen opens (smoke test).
        assertEquals(R.id.invoiceDetailFragment, activity.destination())
    }

    @Test
    fun buttonsAreDisabled_whileThePdfIsBeingMade_andASecondTapIsIgnored() {
        sale(null)
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val realMaker = container.invoicePdfMaker
        container.invoicePdfMaker = object : InvoicePdfMaker {
            override suspend fun make(invoiceId: Long): PdfResult {
                calls++
                gate.await()
                return realMaker.make(invoiceId)
            }
        }
        val activity = openOnlyInvoice()

        activity.click(R.id.shareButton)
        val share = activity.findViewById<Button>(R.id.shareButton)
        waitUntil { !share.isEnabled }
        assertEquals("PDF তৈরি হচ্ছে…", share.text.toString())
        assertFalse(activity.findViewById<Button>(R.id.printButton).isEnabled)
        share.performClick()   // disabled: nothing happens
        idle()
        assertEquals(1, calls)

        gate.complete(Unit)
        waitUntil { share.isEnabled }
        assertEquals("PDF শেয়ার করুন", share.text.toString())
        waitUntil { shadowOf(activity).peekNextStartedActivity() != null }
    }

    @Test
    fun failure_showsABengaliMessage_andOpensNothing() {
        sale(null)
        container.invoicePdfMaker = failingMaker(PdfError.STORAGE_FULL)
        val activity = openOnlyInvoice()
        activity.click(R.id.shareButton)
        waitUntil { ShadowToast.getTextOfLatestToast() != null }
        assertEquals(context.getString(R.string.error_storage_full), ShadowToast.getTextOfLatestToast())
        assertEquals(null, shadowOf(activity).peekNextStartedActivity())

        container.invoicePdfMaker = failingMaker(PdfError.FAILED)
        activity.click(R.id.printButton)
        waitUntil { ShadowToast.getTextOfLatestToast() == context.getString(R.string.pdf_error_failed) }
        assertNotEquals(R.id.invoiceListFragment, activity.destination())
    }

    // --- helpers -----------------------------------------------------------------------------

    private fun failingMaker(error: PdfError) = object : InvoicePdfMaker {
        override suspend fun make(invoiceId: Long): PdfResult = PdfResult.Failed(error)
    }

    private fun addCustomer(name: String): Long = runBlocking { container.customerRepository.add(name, phone = "01711000000").value() }

    private fun sale(customerId: Long?): Long = runBlocking {
        container.invoiceRepository.createInvoice(
            NewInvoice(
                customerId = customerId,
                lines = listOf(NewInvoiceLine(null, "বালতি", "পিস", 2, 12_000, 9_000)),
                paidPaisa = if (customerId == null) 24_000 else 10_000,
            ),
        ).value().id
    }

    private fun openOnlyInvoice(): MainActivity {
        val activity = launch()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.invoiceListFragment
        idle()
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        activity.rows(R.id.invoiceList).single().performClick()
        idle()
        assertEquals(R.id.invoiceDetailFragment, activity.destination())
        waitUntil { activity.findViewById<View>(R.id.pdfButtons).visibility == View.VISIBLE }
        return activity
    }

    private fun bangla(text: String) = com.chotodokan.app.domain.BanglaDigits.toBangla(text)

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        return activity
    }

    private fun MainActivity.destination(): Int? =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController.currentDestination?.id

    private fun MainActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idle()
    }

    private fun MainActivity.rows(listId: Int): List<View> {
        val list = findViewById<RecyclerView>(listId) ?: return emptyList()
        if (list.visibility != View.VISIBLE) return emptyList()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY),
        )
        list.layout(0, 0, 1080, 4000)
        return (0 until list.childCount).map { list.getChildAt(it) }
    }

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
