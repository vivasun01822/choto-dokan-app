package com.chotodokan.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.value
import com.chotodokan.app.pdf.InvoicePdfExporter
import com.chotodokan.app.share.CustomerSend
import com.chotodokan.app.share.SendApp
import com.chotodokan.app.testutil.resetFileProviderCache
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import com.chotodokan.app.share.WhatsAppAccountChecker
import com.chotodokan.app.share.WhatsAppAccountStatus
import android.content.DialogInterface

/**
 * "কাস্টমারের নম্বরে পাঠান" on ইনভয়েস বিস্তারিত (ADR-20) on the JVM, API 26 and 35: shown only
 * when there is a number, WhatsApp gets the PDF for the customer's chat, SMS gets the totals.
 * The PDF drawing is a fake here; on the CI emulators a stand-in WhatsApp receives the real PDF.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class InvoiceSendFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    /** What the stand-in contacts say about the WhatsApp account (ADR-21); read by the fake checker. */
    private var account = WhatsAppAccountStatus.HAS_WHATSAPP

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
        resetFileProviderCache()
        container.invoicePdfMaker = InvoicePdfExporter(
            context,
            container.invoiceRepository,
            container.settingsStore,
            render = { _, out -> out.write("%PDF-1.4 fake".toByteArray()); 1 },
        )
        container.whatsAppAccountChecker = WhatsAppAccountChecker { _, _ -> account }
        // Most tests start with the contacts already allowed; the explaining step has its own test.
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.READ_CONTACTS)
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun whatsApp_getsThePdf_forTheCustomersChat() {
        val year = java.time.LocalDate.now().year
        installWhatsApp("com.whatsapp")
        installSmsApp()
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()

        val dialog = openSendChoices(activity)
        assertEquals("নম্বর: ০১৭১১০০০০০০", dialog.findViewById<TextView>(R.id.sendNumberText)!!.text.toString())
        assertTrue(dialog.visible(R.id.whatsAppButton))
        assertTrue(!dialog.visible(R.id.whatsAppBusinessButton))   // not on this phone
        assertTrue(!dialog.visible(R.id.smsButton))                // SMS is off in সেটিংস by default
        assertTrue(!dialog.visible(R.id.contactsButton))
        assertEquals(note(R.string.send_note_has_account, R.string.send_note_whatsapp), dialog.note())

        dialog.findViewById<Button>(R.id.whatsAppButton)!!.performClick()
        idle()
        waitUntil { shadowOf(activity).peekNextStartedActivity() != null }
        val send = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("com.whatsapp", send.`package`)
        assertEquals("application/pdf", send.type)
        assertEquals("8801711000000@s.whatsapp.net", send.getStringExtra(CustomerSend.EXTRA_WHATSAPP_JID))
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content://com.chotodokan.app.fileprovider/invoices/invoice-$year-0001.pdf", uri.toString())
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertTrue(String(bytes).startsWith("%PDF"))
        assertTrue(!dialog.isShowing)
    }

    @Test
    fun whatsAppBusiness_isOfferedToo_whenThePhoneHasIt() {
        installWhatsApp("com.whatsapp.w4b")
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertTrue(!dialog.visible(R.id.whatsAppButton))
        assertTrue(dialog.visible(R.id.whatsAppBusinessButton))
        assertTrue(!dialog.visible(R.id.smsButton))

        dialog.findViewById<Button>(R.id.whatsAppBusinessButton)!!.performClick()
        idle()
        waitUntil { shadowOf(activity).peekNextStartedActivity() != null }
        val send = shadowOf(activity).nextStartedActivity
        assertEquals("com.whatsapp.w4b", send.`package`)
        assertEquals("8801711000000@s.whatsapp.net", send.getStringExtra(CustomerSend.EXTRA_WHATSAPP_JID))
    }

    @Test
    fun sms_turnedOnInSettings_withoutWhatsApp_opensTheMessagesApp_withTheTotals() {
        installSmsApp()
        container.sendSettings.setSmsEnabled(true)
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertTrue(!dialog.visible(R.id.whatsAppButton))
        assertTrue(dialog.visible(R.id.smsButton))
        assertEquals(note(R.string.send_note_no_whatsapp, R.string.send_note_sms, R.string.send_note_share), dialog.note())

        dialog.findViewById<Button>(R.id.smsButton)!!.performClick()
        idle()
        waitUntil { shadowOf(activity).peekNextStartedActivity() != null }
        val sms = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("smsto:01711000000", sms.data.toString())
        val body = sms.getStringExtra(CustomerSend.EXTRA_SMS_BODY)!!
        assertTrue(body, body.contains("মোট: ৳২৪০"))
        assertTrue(body, body.contains("জমা: ৳১০০"))
        assertTrue(body, body.contains("বাকি: ৳১৪০"))
    }

    @Test
    fun numberWhatsAppCannotReach_offersOnlySms() {
        installWhatsApp("com.whatsapp")
        installSmsApp()
        sale(addCustomer("রহিম", "029567890"))   // a land line
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertTrue(!dialog.visible(R.id.whatsAppButton))
        assertTrue(!dialog.visible(R.id.smsButton))   // SMS off in সেটিংস
        assertEquals(note(R.string.send_note_number_not_whatsapp, R.string.send_note_share), dialog.note())
        assertEquals(context.getString(R.string.send_toast_no_whatsapp), ShadowToast.getTextOfLatestToast())
        dialog.dismiss()

        container.sendSettings.setSmsEnabled(true)
        val again = openSendChoices(activity)
        assertTrue(!again.visible(R.id.whatsAppButton))
        assertTrue(again.visible(R.id.smsButton))
        assertEquals(
            note(R.string.send_note_number_not_whatsapp, R.string.send_note_sms, R.string.send_note_share),
            again.note(),
        )
    }

    @Test
    fun contactsSayNoWhatsApp_showsTheMessage_andStillLetsTheOwnerTry() {
        installWhatsApp("com.whatsapp")
        account = WhatsAppAccountStatus.NO_WHATSAPP
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertEquals("এই নম্বরে WhatsApp অ্যাকাউন্ট নেই", ShadowToast.getTextOfLatestToast())
        assertEquals(note(R.string.send_note_no_account, R.string.send_note_share), dialog.note())
        assertTrue(dialog.visible(R.id.whatsAppButton))   // the contacts can be behind a number just saved
        assertTrue(!dialog.visible(R.id.contactsButton))
    }

    @Test
    fun numberNotSavedInContacts_saysItCouldNotBeLookedUp() {
        installWhatsApp("com.whatsapp")
        account = WhatsAppAccountStatus.NOT_IN_CONTACTS
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertEquals(note(R.string.send_note_whatsapp, R.string.send_note_not_in_contacts), dialog.note())
        assertTrue(dialog.visible(R.id.whatsAppButton))
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun firstSend_explainsWhyContacts_andNotNow_stillOpensTheList_onlyOnce() {
        installWhatsApp("com.whatsapp")
        shadowOf(context as android.app.Application).denyPermissions(android.Manifest.permission.READ_CONTACTS)
        account = WhatsAppAccountStatus.NOT_ALLOWED
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()

        activity.click(R.id.sendCustomerButton)
        val explain = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(context.getString(R.string.send_contacts_message), explain.findViewById<TextView>(android.R.id.message)!!.text.toString())
        explain.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()   // এখন না
        idle()
        waitUntil { (ShadowDialog.getLatestDialog() as AlertDialog).findViewById<View>(R.id.sendNoteText) != null }
        val list = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(note(R.string.send_note_whatsapp, R.string.send_note_contacts_not_allowed), list.note())
        assertTrue(list.visible(R.id.contactsButton))
        assertTrue(list.visible(R.id.whatsAppButton))
        list.dismiss()

        // Asked once: the next tap goes straight to the list.
        val again = openSendChoices(activity)
        assertTrue(again.visible(R.id.contactsButton))
    }

    @Test
    fun walkInSale_hasNoNumber_soNoButton() {
        installWhatsApp("com.whatsapp")
        installSmsApp()
        sale(null)
        val activity = openOnlyInvoice()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.sendCustomerButton).visibility)
    }

    @Test
    fun customerWithoutANumber_hasNoButton() {
        installWhatsApp("com.whatsapp")
        installSmsApp()
        sale(addCustomer("করিম", null))
        val activity = openOnlyInvoice()
        assertEquals(View.GONE, activity.findViewById<View>(R.id.sendCustomerButton).visibility)
    }

    @Test
    fun numberAddedAfterTheSale_isUsed_andANumberTakenOffHidesTheButton() {
        installSmsApp()
        container.sendSettings.setSmsEnabled(true)
        val customerId = addCustomer("করিম", null)
        sale(customerId)
        runBlocking { container.customerRepository.update(customerId, "করিম", "01811000000", null).value() }
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertEquals("নম্বর: ০১৮১১০০০০০০", dialog.findViewById<TextView>(R.id.sendNumberText)!!.text.toString())
        dialog.findViewById<Button>(R.id.smsButton)!!.performClick()
        idle()
        waitUntil { shadowOf(activity).peekNextStartedActivity() != null }
        assertEquals("smsto:01811000000", shadowOf(activity).nextStartedActivity.data.toString())
        scenario?.close()

        runBlocking { container.customerRepository.update(customerId, "করিম", null, null).value() }
        val again = openOnlyInvoice()
        assertEquals(View.GONE, again.findViewById<View>(R.id.sendCustomerButton).visibility)
    }

    @Test
    fun noWhatsAppOnThePhone_andSmsOff_saysSo_andOffersNothingToTap() {
        installSmsApp()
        sale(addCustomer("রহিম", "01711000000"))
        val activity = openOnlyInvoice()
        val dialog = openSendChoices(activity)
        assertTrue(!dialog.visible(R.id.whatsAppButton))
        assertTrue(!dialog.visible(R.id.whatsAppBusinessButton))
        assertTrue(!dialog.visible(R.id.smsButton))
        assertEquals(note(R.string.send_note_no_whatsapp, R.string.send_note_share), dialog.note())
        assertNull(shadowOf(activity).peekNextStartedActivity())
    }

    @Test
    fun installedCheck_findsOnlyWhatThePhoneHas() {
        assertEquals(emptyList<SendApp>(), CustomerSend.installed(context.packageManager, "01711000000"))
        installSmsApp()
        installWhatsApp("com.whatsapp.w4b")
        assertEquals(
            listOf(SendApp.WHATSAPP_BUSINESS, SendApp.SMS),
            CustomerSend.installed(context.packageManager, "01711000000"),
        )
    }

    // --- helpers -----------------------------------------------------------------------------

    private fun installWhatsApp(packageName: String) {
        val component = ComponentName(packageName, "$packageName.ContactPicker")
        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_SEND).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataType("application/pdf")
            },
        )
    }

    private fun installSmsApp() {
        val component = ComponentName("com.android.messaging", "com.android.messaging.ui.conversation.LaunchConversationActivity")
        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_SENDTO).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("smsto")
            },
        )
    }

    private fun addCustomer(name: String, phone: String?): Long =
        runBlocking { container.customerRepository.add(name, phone = phone).value() }

    private fun sale(customerId: Long?): Long = runBlocking {
        container.invoiceRepository.createInvoice(
            NewInvoice(
                customerId = customerId,
                lines = listOf(NewInvoiceLine(null, "বালতি", "পিস", 2, 12_000, 9_000)),
                paidPaisa = if (customerId == null) 24_000 else 10_000,
            ),
        ).value().id
    }

    private fun openSendChoices(activity: MainActivity): AlertDialog {
        val button = activity.findViewById<Button>(R.id.sendCustomerButton)
        assertEquals(View.VISIBLE, button.visibility)
        assertEquals("কাস্টমারের নম্বরে পাঠান", button.text.toString())
        val before = ShadowDialog.getLatestDialog()
        activity.click(R.id.sendCustomerButton)
        // The WhatsApp account is looked up off the main thread before the list opens.
        waitUntil {
            val latest = ShadowDialog.getLatestDialog()
            latest != null && latest !== before && latest.findViewById<View>(R.id.sendNoteText) != null
        }
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        return dialog
    }

    private fun AlertDialog.note(): String = findViewById<TextView>(R.id.sendNoteText)!!.text.toString()

    private fun note(vararg ids: Int): String = ids.joinToString(" ") { context.getString(it) }

    private fun AlertDialog.visible(id: Int): Boolean = findViewById<View>(id)!!.visibility == View.VISIBLE

    /** Opens today's invoice list and its only row. */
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
        return (0 until list.childCount).map { list.getChildAt(it) }.filter { it.id != R.id.invoiceListHeader }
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
