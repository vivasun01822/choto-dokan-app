package com.chotodokan.app

import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.value
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * Milestone 4 acceptance flows on the JVM, on API 26 and 35, with the app's real file database.
 * Invoices are created through [com.chotodokan.app.data.repository.InvoiceRepository] because the
 * invoice screens arrive in Milestone 5. See docs/05-milestones.md for what this does not cover.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class CustomerFlowTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val container get() = (context as ChotoDokanApp).container
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        runBlocking { assertTrue(container.settingsStore.setLoggedIn(true)) }
    }

    @After
    fun tearDown() {
        scenario?.close()
        container.database.close()
    }

    @Test
    fun addCustomerThroughForm_isListedWithNoDue() {
        val activity = launch()
        activity.openCustomersTab()
        assertEquals(context.getString(R.string.customer_list_empty), activity.text(R.id.emptyText))

        activity.findViewById<View>(R.id.newCustomerButton).performClick()
        idle()
        assertEquals(R.id.customerFormFragment, activity.navController().currentDestination?.id)
        activity.input(R.id.nameInput, "রহিম মিয়া")
        activity.input(R.id.phoneInput, "০১৭১১ ০০০০০০")
        activity.findViewById<View>(R.id.saveButton).performClick()

        waitUntil { activity.navController().currentDestination?.id == R.id.customerListFragment }
        waitUntil { activity.customerRows().isNotEmpty() }
        val row = activity.customerRows().single()
        assertEquals("রহিম মিয়া", row.text(R.id.customerName))
        assertEquals("০১৭১১০০০০০০", row.text(R.id.customerPhone))
        assertEquals("বাকি নেই", row.text(R.id.customerDue))
        val saved = runBlocking { container.customerRepository.observeActiveWithDue().first().single().customer }
        assertEquals("01711000000", saved.phone)
    }

    @Test
    fun form_showsErrors_forMissingNameAndBadPhone() {
        val activity = launch()
        activity.openCustomersTab()
        activity.findViewById<View>(R.id.newCustomerButton).performClick()
        idle()
        activity.input(R.id.phoneInput, "12ab")
        activity.findViewById<View>(R.id.saveButton).performClick()
        idle()

        assertEquals(context.getString(R.string.customer_error_name_empty), activity.error(R.id.nameLayout))
        assertEquals(context.getString(R.string.customer_error_phone_invalid), activity.error(R.id.phoneLayout))
        assertEquals(R.id.customerFormFragment, activity.navController().currentDestination?.id)
    }

    @Test
    fun due_isShownInListAndDetail() {
        val customerId = addCustomer("করিম")
        sale(customerId, total = 125_000, paid = 25_000)

        val activity = launch()
        activity.openCustomersTab()
        waitUntil { activity.customerRows().size == 1 }
        assertEquals("বাকি ৳১,০০০", activity.customerRows().single().text(R.id.customerDue))

        activity.customerRows().single().performClick()
        idle()
        assertEquals(R.id.customerDetailFragment, activity.navController().currentDestination?.id)
        waitUntil { activity.detailRows().isNotEmpty() }
        assertEquals("বাকি ৳১,০০০", activity.detailText(R.id.headerDue))
        assertTrue(activity.detailTexts().any { it.startsWith("মোট ৳১,২৫০") })
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.payButton).visibility)
    }

    @Test
    fun paymentAboveDue_isRejectedWithMessage_andValidPaymentLowersDue() {
        val customerId = addCustomer("করিম")
        sale(customerId, total = 100_000, paid = 0)

        val activity = launch()
        activity.openCustomersTab()
        waitUntil { activity.customerRows().size == 1 }
        activity.customerRows().single().performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.payButton).visibility == View.VISIBLE }
        activity.findViewById<View>(R.id.payButton).performClick()
        idle()
        assertEquals(R.id.paymentFragment, activity.navController().currentDestination?.id)
        waitUntil { activity.text(R.id.limitText) == "সর্বোচ্চ জমা নেওয়া যাবে: ৳১,০০০" }

        activity.input(R.id.amountInput, "১৫০০")
        activity.findViewById<View>(R.id.saveButton).performClick()
        idle()
        assertEquals("বাকি ৳১,০০০ এর বেশি জমা নেওয়া যাবে না", activity.error(R.id.amountLayout))
        assertEquals(R.id.paymentFragment, activity.navController().currentDestination?.id)
        assertTrue(runBlocking { container.customerRepository.observePayments(customerId).first() }.isEmpty())

        activity.input(R.id.amountInput, "৪০০")
        activity.input(R.id.noteInput, "নগদ")
        activity.findViewById<View>(R.id.saveButton).performClick()
        waitUntil { activity.navController().currentDestination?.id == R.id.customerDetailFragment }
        waitUntil { activity.detailText(R.id.headerDue) == "বাকি ৳৬০০" }
        assertTrue(activity.detailTexts().contains("৳৪০০"))
        assertTrue(activity.detailTexts().contains("নগদ"))
    }

    @Test
    fun paymentScreen_withNothingOwed_saysSo() {
        val customerId = addCustomer("করিম")
        val activity = launch()
        activity.navController().navigate(
            R.id.action_global_payment,
            android.os.Bundle().apply { putLong("customerId", customerId) },
        )
        idle()
        waitUntil { activity.text(R.id.limitText) == context.getString(R.string.payment_error_no_due) }
        activity.input(R.id.amountInput, "১০")
        activity.findViewById<View>(R.id.saveButton).performClick()
        idle()
        assertEquals(context.getString(R.string.payment_error_no_due), activity.error(R.id.amountLayout))
    }

    @Test
    fun archivedCustomer_isHiddenFromList_butKeptOnOldInvoices_andInArchivedList() {
        val customerId = addCustomer("রহিম")
        val invoiceId = sale(customerId, total = 50_000, paid = 50_000)

        val activity = launch()
        activity.openCustomersTab()
        waitUntil { activity.customerRows().size == 1 }
        activity.customerRows().single().performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.editButton).visibility == View.VISIBLE }
        activity.findViewById<View>(R.id.editButton).performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.archiveButton).visibility == View.VISIBLE }
        activity.findViewById<View>(R.id.archiveButton).performClick()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()

        // Back on the detail screen, which now says the customer is archived.
        waitUntil { activity.navController().currentDestination?.id == R.id.customerDetailFragment }
        waitUntil { activity.detailRows().isNotEmpty() && activity.detailVisible(R.id.headerArchivedNote) }

        activity.navController().popBackStack()
        idle()
        waitUntil { activity.findViewById<View>(R.id.emptyText).visibility == View.VISIBLE }
        assertTrue(activity.customerRows().isEmpty())

        // The old invoice still shows the customer's name (snapshot, rule 3).
        val invoice = runBlocking { container.invoiceRepository.getWithItems(invoiceId) }!!.invoice
        assertEquals("রহিম", invoice.customerNameSnapshot)
        assertEquals(customerId, invoice.customerId)

        activity.findViewById<View>(R.id.showArchivedButton).performClick()
        idle()
        assertEquals(R.id.archivedCustomersFragment, activity.navController().currentDestination?.id)
        waitUntil { activity.customerRows().size == 1 }
        assertEquals("রহিম", activity.customerRows().single().text(R.id.customerName))
    }

    @Test
    fun paymentOnCancelledInvoice_isShownAsVoid() {
        val customerId = addCustomer("করিম")
        val invoiceId = sale(customerId, total = 100_000, paid = 0)
        runBlocking {
            container.customerRepository.recordPayment(customerId, 30_000, invoiceId = invoiceId).value()
            container.invoiceRepository.cancelInvoice(invoiceId).value()
        }

        val activity = launch()
        activity.openCustomersTab()
        waitUntil { activity.customerRows().size == 1 }
        assertEquals("বাকি নেই", activity.customerRows().single().text(R.id.customerDue))
        activity.customerRows().single().performClick()
        idle()
        waitUntil { activity.detailRows().isNotEmpty() }
        val texts = activity.detailTexts()
        assertTrue(texts.contains(context.getString(R.string.invoice_status_cancelled)))
        assertTrue(texts.contains(context.getString(R.string.payment_row_voided)))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.payButton).visibility)
    }

    @Test
    fun unlinkedPaymentBeforeCancel_showsMoneyOwedToCustomer() {
        val customerId = addCustomer("করিম")
        val invoiceId = sale(customerId, total = 100_000, paid = 0)
        runBlocking {
            container.customerRepository.recordPayment(customerId, 100_000).value()
            container.invoiceRepository.cancelInvoice(invoiceId).value()
        }

        val activity = launch()
        activity.openCustomersTab()
        waitUntil { activity.customerRows().size == 1 }
        assertEquals("কাস্টমার পাবেন ৳১,০০০", activity.customerRows().single().text(R.id.customerDue))
        activity.customerRows().single().performClick()
        idle()
        waitUntil { activity.detailRows().isNotEmpty() }
        assertTrue(activity.detailVisible(R.id.headerShopOwesNote))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.payButton).visibility)
    }

    // --- helpers ---

    private fun addCustomer(name: String): Long = runBlocking { container.customerRepository.add(name).value() }

    private fun sale(customerId: Long, total: Long, paid: Long): Long = runBlocking {
        container.invoiceRepository.createInvoice(
            NewInvoice(
                customerId = customerId,
                lines = listOf(NewInvoiceLine(null, "বালতি", "পিস", 1, total, total / 2)),
                paidPaisa = paid,
            ),
        ).value().id
    }

    private fun launch(): MainActivity {
        val newScenario = ActivityScenario.launch(MainActivity::class.java)
        scenario = newScenario
        lateinit var activity: MainActivity
        newScenario.onActivity { activity = it }
        idle()
        return activity
    }

    private fun MainActivity.openCustomersTab() {
        findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.customerListFragment
        idle()
        assertEquals(R.id.customerListFragment, navController().currentDestination?.id)
        waitUntil { findViewById<View>(R.id.emptyText).visibility == View.VISIBLE || customerRows().isNotEmpty() }
    }

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun MainActivity.laidOutChildren(listId: Int): List<View> {
        val list = findViewById<RecyclerView>(listId) ?: return emptyList()
        if (list.visibility != View.VISIBLE) return emptyList()
        list.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.EXACTLY),
        )
        list.layout(0, 0, 1080, 4000)
        return (0 until list.childCount).map { list.getChildAt(it) }
    }

    private fun MainActivity.customerRows(): List<View> = laidOutChildren(R.id.customerList)

    private fun MainActivity.detailRows(): List<View> = laidOutChildren(R.id.detailList)

    /** Every visible text on the detail list. */
    private fun MainActivity.detailTexts(): List<String> = detailRows().flatMap { it.visibleTexts() }

    private fun MainActivity.detailText(id: Int): String? =
        detailRows().firstNotNullOfOrNull { it.findViewById<TextView>(id) }?.text?.toString()

    private fun MainActivity.detailVisible(id: Int): Boolean =
        detailRows().firstNotNullOfOrNull { it.findViewById<View>(id) }?.visibility == View.VISIBLE

    private fun View.visibleTexts(): List<String> = when {
        visibility != View.VISIBLE -> emptyList()
        this is TextView -> listOf(text.toString())
        this is android.view.ViewGroup -> (0 until childCount).flatMap { getChildAt(it).visibleTexts() }
        else -> emptyList()
    }

    private fun MainActivity.input(id: Int, text: String) {
        findViewById<TextInputEditText>(id).setText(text)
        idle()
    }

    private fun MainActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun MainActivity.error(id: Int): String? = findViewById<TextInputLayout>(id).error?.toString()

    private fun View.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Database work runs on background threads; keep the main looper moving until done. */
    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "Condition not met within 5 seconds" }
            Thread.sleep(10)
            idle()
        }
    }
}
