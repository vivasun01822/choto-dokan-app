package com.chotodokan.app

import android.app.DatePickerDialog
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.time.LocalDate
import java.time.ZoneId

/**
 * Milestone 5 acceptance flows on the JVM, on API 26 and 35, with the app's real file database:
 * new invoice through the screens, list filters, details, cancel with reason, and the links from
 * কাস্টমার বিস্তারিত. See docs/05-milestones.md for what this does not cover.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class InvoiceFlowTest {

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
    fun newInvoice_forACustomer_throughTheScreens_createsDueAndOpensDetails() {
        addProduct("বালতি", 12_000, 9_000)
        val customerId = addCustomer("রহিম")

        val activity = launch()
        activity.openInvoicesTab()
        activity.click(R.id.newInvoiceButton)
        assertEquals(R.id.newInvoiceFragment, activity.destination())
        assertEquals("সাধারণ ক্রেতা", activity.text(R.id.customerNameText))

        // Customer picker
        activity.click(R.id.chooseCustomerButton)
        assertEquals(R.id.invoiceCustomerPickerFragment, activity.destination())
        waitUntil { activity.rows(R.id.pickList).isNotEmpty() }
        activity.rows(R.id.pickList).single().performClick()
        idle()
        waitUntil { activity.destination() == R.id.newInvoiceFragment && activity.text(R.id.customerNameText) == "রহিম" }
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.paidLayout).visibility)

        // Product picker, twice the same product, then + once more
        repeat(2) {
            activity.click(R.id.addProductButton)
            assertEquals(R.id.invoiceProductPickerFragment, activity.destination())
            waitUntil { activity.rows(R.id.pickList).isNotEmpty() }
            activity.rows(R.id.pickList).single().performClick()
            idle()
            waitUntil { activity.destination() == R.id.newInvoiceFragment && activity.rows(R.id.lineList).isNotEmpty() }
        }
        waitUntil { activity.rows(R.id.lineList).single().text(R.id.quantityButton) == "২" }
        activity.rows(R.id.lineList).single().findViewById<View>(R.id.plusButton).performClick()
        idle()
        // The line list is a ListAdapter, which works out changes off the main thread.
        waitUntil { activity.rows(R.id.lineList).single().text(R.id.quantityButton) == "৩" }
        assertEquals("মোট: ৳৩৬০", activity.text(R.id.totalText))

        // জমা is required for a saved customer.
        activity.click(R.id.createButton)
        assertEquals(context.getString(R.string.invoice_error_paid_empty), activity.error(R.id.paidLayout))

        activity.input(R.id.discountInput, "১০")
        activity.input(R.id.paidInput, "২০০")
        assertEquals("বাকি: ৳১৫০", activity.text(R.id.dueText))
        activity.click(R.id.createButton)

        waitUntil { activity.destination() == R.id.invoiceDetailFragment }
        assertEquals(context.getString(R.string.invoice_saved), ShadowToast.getTextOfLatestToast())
        waitUntil { activity.findViewById<View>(R.id.detailScroll).visibility == View.VISIBLE }
        val year = LocalDate.now().year
        assertEquals("ইনভয়েস ${bangla("$year-0001")}", activity.text(R.id.numberText))
        assertEquals("কাস্টমার: রহিম", activity.text(R.id.customerText))
        assertEquals("মোট: ৳৩৫০", activity.text(R.id.totalText))
        assertEquals("বিক্রির সময় বাকি: ৳১৫০", activity.text(R.id.unpaidText))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.cancelledBox).visibility)
        assertEquals(150_00L, runBlocking { container.customerRepository.getDue(customerId) })

        // Back goes to the list, not to the finished form.
        activity.findViewById<View>(R.id.backButton).performClick()
        idle()
        assertEquals(R.id.invoiceListFragment, activity.destination())
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        assertEquals("রহিম", activity.rows(R.id.invoiceList).single().text(R.id.invoiceCustomer))
    }

    @Test
    fun walkIn_hasNoPaidField_andIsSavedFullyPaid() {
        addProduct("মগ", 5_050, 3_000)
        val activity = launch()
        activity.openInvoicesTab()
        activity.click(R.id.newInvoiceButton)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.paidLayout).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.walkInNote).visibility)

        activity.click(R.id.addProductButton)
        waitUntil { activity.rows(R.id.pickList).isNotEmpty() }
        activity.rows(R.id.pickList).single().performClick()
        idle()
        waitUntil { activity.rows(R.id.lineList).isNotEmpty() }
        assertEquals("বাকি: ৳০", activity.text(R.id.dueText))
        activity.click(R.id.createButton)

        waitUntil { activity.destination() == R.id.invoiceDetailFragment }
        val invoice = runBlocking { container.invoiceRepository.observeAll().first().single() }
        assertNull(invoice.customerId)
        assertEquals(5_050, invoice.totalPaisa)
        assertEquals(5_050, invoice.paidPaisa)
    }

    @Test
    fun linePrice_canBeChangedForThisInvoiceOnly_withBelowCostWarning() {
        val productId = addProduct("বালতি", 12_000, 9_000)
        val activity = launch()
        activity.openInvoicesTab()
        activity.click(R.id.newInvoiceButton)
        activity.click(R.id.addProductButton)
        waitUntil { activity.rows(R.id.pickList).isNotEmpty() }
        activity.rows(R.id.pickList).single().performClick()
        idle()
        waitUntil { activity.rows(R.id.lineList).isNotEmpty() }

        activity.rows(R.id.lineList).single().findViewById<View>(R.id.changePriceButton).performClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.findViewById<TextInputEditText>(R.id.dialogInput)!!.setText("৮০")
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        waitUntil { activity.rows(R.id.lineList).single().text(R.id.linePrice) == "দাম ৳৮০ / পিস" }
        val line = activity.rows(R.id.lineList).single()
        assertEquals("কেনা দাম ৳৯০, এর চেয়ে কম দামে বিক্রি হচ্ছে", line.text(R.id.belowCostWarning))
        assertEquals(12_000, runBlocking { container.productRepository.getById(productId)!!.salePricePaisa })
    }

    @Test
    fun leavingAStartedInvoice_asksFirst() {
        addProduct("বালতি", 12_000, 9_000)
        val activity = launch()
        activity.openInvoicesTab()
        activity.click(R.id.newInvoiceButton)

        // Nothing entered yet: back leaves without asking.
        activity.findViewById<View>(R.id.backButton).performClick()
        idle()
        assertEquals(R.id.invoiceListFragment, activity.destination())

        activity.click(R.id.newInvoiceButton)
        activity.click(R.id.addProductButton)
        waitUntil { activity.rows(R.id.pickList).isNotEmpty() }
        activity.rows(R.id.pickList).single().performClick()
        idle()
        waitUntil { activity.rows(R.id.lineList).isNotEmpty() }

        activity.findViewById<View>(R.id.backButton).performClick()
        idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertTrue(dialog.isShowing)
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals(R.id.newInvoiceFragment, activity.destination())
        assertEquals(1, activity.rows(R.id.lineList).size)

        activity.findViewById<View>(R.id.backButton).performClick()
        idle()
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(R.id.invoiceListFragment, activity.destination())
        assertEquals(0, runBlocking { container.invoiceRepository.observeAll().first().size })
    }

    @Test
    fun cancel_needsAReasonAndConfirmation_thenStaysListedAsCancelled_andLeavesTheDue() {
        val customerId = addCustomer("করিম")
        val invoiceId = sale(customerId, price = 50_000, paid = 20_000)
        assertEquals(30_000L, runBlocking { container.customerRepository.getDue(customerId) })

        val activity = launch()
        activity.openInvoicesTab()
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        activity.rows(R.id.invoiceList).single().performClick()
        idle()
        assertEquals(R.id.invoiceDetailFragment, activity.destination())
        waitUntil { activity.findViewById<View>(R.id.cancelButton).visibility == View.VISIBLE }
        activity.click(R.id.cancelButton)
        assertEquals(R.id.invoiceCancelFragment, activity.destination())
        waitUntil { activity.findViewById<View>(R.id.contentBox).visibility == View.VISIBLE }
        assertEquals("কাস্টমারকে ফেরত দিতে হবে: ৳২০০", activity.text(R.id.refundText))

        // The reason is required.
        activity.click(R.id.cancelButton)
        assertEquals(context.getString(R.string.cancel_reason_empty), activity.error(R.id.reasonLayout))

        activity.input(R.id.reasonInput, "ভুল দাম")
        activity.click(R.id.cancelButton)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        assertEquals(context.getString(R.string.cancel_confirm_yes), dialog.getButton(DialogInterface.BUTTON_POSITIVE).text.toString())
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()

        waitUntil { activity.destination() == R.id.invoiceDetailFragment }
        assertEquals("ইনভয়েস বাতিল হয়েছে। কাস্টমারকে ৳২০০ ফেরত দিন।", ShadowToast.getTextOfLatestToast())
        waitUntil { activity.findViewById<View>(R.id.cancelledBox).visibility == View.VISIBLE }
        assertEquals("বাতিল", activity.text(R.id.cancelledLabel))
        assertEquals("কারণ: ভুল দাম", activity.text(R.id.cancelReasonText))
        assertEquals("কাস্টমারকে ফেরত দেওয়ার টাকা: ৳২০০", activity.text(R.id.refundText))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.cancelButton).visibility)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.payButton).visibility)
        assertEquals(0L, runBlocking { container.customerRepository.getDue(customerId) })

        activity.findViewById<View>(R.id.backButton).performClick()
        idle()
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        val row = activity.rows(R.id.invoiceList).single()
        assertEquals(View.VISIBLE, row.findViewById<View>(R.id.invoiceStatus).visibility)
        assertEquals("বাতিল", row.text(R.id.invoiceStatus))
        assertTrue(runBlocking { container.invoiceRepository.getWithItems(invoiceId)!!.items.isNotEmpty() })
    }

    @Test
    fun cancelDialog_no_keepsTheInvoiceActive() {
        val invoiceId = sale(addCustomer("করিম"), price = 10_000, paid = 0)
        val activity = launch()
        activity.openInvoicesTab()
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        activity.rows(R.id.invoiceList).single().performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.cancelButton).visibility == View.VISIBLE }
        activity.click(R.id.cancelButton)
        waitUntil { activity.findViewById<View>(R.id.contentBox).visibility == View.VISIBLE }
        assertEquals(context.getString(R.string.cancel_no_refund), activity.text(R.id.refundText))
        activity.input(R.id.reasonInput, "ভুল")
        activity.click(R.id.cancelButton)
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()

        assertEquals(R.id.invoiceCancelFragment, activity.destination())
        assertEquals(
            com.chotodokan.app.data.entity.InvoiceStatus.ACTIVE,
            runBlocking { container.invoiceRepository.getWithItems(invoiceId)!!.invoice.status },
        )
    }

    @Test
    fun filters_todayMonthAll() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val lastYear = today.minusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()
        sale(null, price = 1_000, paid = 1_000)
        sale(null, price = 2_000, paid = 2_000, date = lastYear)

        val activity = launch()
        activity.openInvoicesTab()
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        assertEquals("মোট ৳১০", activity.rows(R.id.invoiceList).single().text(R.id.invoiceTotal))

        activity.click(R.id.filterAll)
        waitUntil { activity.rows(R.id.invoiceList).size == 2 }

        activity.click(R.id.filterMonth)
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }

        activity.click(R.id.filterToday)
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
    }

    @Test
    fun filters_yesterdayWeekCustom_withLiveTotals() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun noon(day: LocalDate) = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val tenDaysAgo = today.minusDays(10)
        sale(null, price = 1_000, paid = 1_000)
        val cancelled = sale(null, price = 5_000, paid = 5_000)
        runBlocking { container.invoiceRepository.cancelInvoice(cancelled).value() }
        sale(null, price = 2_000, paid = 2_000, date = noon(today.minusDays(1)))
        sale(null, price = 4_000, paid = 4_000, date = noon(today.minusDays(5)))
        sale(null, price = 8_000, paid = 8_000, date = noon(tenDaysAgo))

        val activity = launch()
        activity.openInvoicesTab()
        // আজ: the cancelled invoice is listed but left out of the sales total.
        waitUntil { activity.rows(R.id.invoiceList).size == 2 }
        assertEquals(summary("১", "৳১০"), activity.text(R.id.summaryText))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.cancelledText).visibility)
        assertEquals(context.getString(R.string.invoice_summary_cancelled, "১"), activity.text(R.id.cancelledText))
        assertEquals(View.GONE, activity.findViewById<View>(R.id.customBox).visibility)

        activity.click(R.id.filterYesterday)
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        assertEquals(summary("১", "৳২০"), activity.text(R.id.summaryText))
        assertEquals(
            context.getString(R.string.invoice_range_one_day, com.chotodokan.app.domain.BanglaDates.day(today.minusDays(1))),
            activity.text(R.id.rangeText),
        )
        assertEquals(View.GONE, activity.findViewById<View>(R.id.cancelledText).visibility)

        activity.click(R.id.filterWeek)
        waitUntil { activity.rows(R.id.invoiceList).size == 4 }
        assertEquals(summary("৩", "৳৭০"), activity.text(R.id.summaryText))

        activity.click(R.id.filterAll)
        waitUntil { activity.rows(R.id.invoiceList).size == 5 }
        assertEquals(summary("৪", "৳১৫০"), activity.text(R.id.summaryText))
        assertEquals(context.getString(R.string.invoice_range_all), activity.text(R.id.rangeText))

        // তারিখ বাছুন asks for the first day, then the last.
        activity.click(R.id.filterCustom)
        activity.answerDatePicker(tenDaysAgo)
        activity.answerDatePicker(tenDaysAgo)
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        assertEquals(summary("১", "৳৮০"), activity.text(R.id.summaryText))
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.customBox).visibility)
        val day = com.chotodokan.app.domain.BanglaDates.day(tenDaysAgo)
        assertEquals(context.getString(R.string.invoice_start_button, day), activity.text(R.id.invoiceStartButton))
        assertEquals(context.getString(R.string.invoice_end_button, day), activity.text(R.id.invoiceEndButton))

        // Moving the last day on to today brings in everything from ten days ago.
        activity.click(R.id.invoiceEndButton)
        activity.answerDatePicker(today)
        waitUntil { activity.rows(R.id.invoiceList).size == 5 }
        assertEquals(summary("৪", "৳১৫০"), activity.text(R.id.summaryText))
    }

    @Test
    fun lastMonth_showsOnlyTheMonthBefore() {
        val zone = ZoneId.systemDefault()
        val firstOfLastMonth = LocalDate.now(zone).withDayOfMonth(1).minusMonths(1)
        fun noon(day: LocalDate) = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        sale(null, price = 1_000, paid = 1_000, date = noon(firstOfLastMonth))
        sale(null, price = 2_000, paid = 2_000, date = noon(firstOfLastMonth.plusMonths(1).minusDays(1)))
        sale(null, price = 4_000, paid = 4_000, date = noon(firstOfLastMonth.minusDays(1)))

        val activity = launch()
        activity.openInvoicesTab()
        activity.click(R.id.filterLastMonth)
        waitUntil { activity.rows(R.id.invoiceList).size == 2 }
        assertEquals(summary("২", "৳৩০"), activity.text(R.id.summaryText))
    }

    @Test
    fun emptyFilter_offersAllInvoices() {
        val zone = ZoneId.systemDefault()
        val lastYear = LocalDate.now(zone).minusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()
        sale(null, price = 1_000, paid = 1_000, date = lastYear)

        val activity = launch()
        activity.openInvoicesTab()
        // আজ is empty too and offers সব as well, so wait for গতকাল's own message.
        activity.click(R.id.filterYesterday)
        waitUntil { activity.headerText(R.id.emptyText) == context.getString(R.string.invoice_list_empty_range) }
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.showAllButton).visibility)
        assertEquals(summary("০", "৳০"), activity.text(R.id.summaryText))

        activity.click(R.id.showAllButton)
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        assertEquals(R.id.filterAll, activity.findViewById<com.google.android.material.chip.ChipGroup>(R.id.filterGroup).checkedChipId)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.emptyBox).visibility)
    }

    /** A text in the list's header item, once the list has laid it out; null before that. */
    private fun MainActivity.headerText(id: Int): String? {
        rows(R.id.invoiceList)
        return findViewById<TextView>(id)?.text?.toString()
    }

    private fun summary(count: String, sales: String) = context.getString(R.string.invoice_summary, count, sales)

    private fun MainActivity.answerDatePicker(day: LocalDate) {
        idle()
        val dialog = ShadowDialog.getLatestDialog() as DatePickerDialog
        assertTrue(dialog.isShowing)
        dialog.updateDate(day.year, day.monthValue - 1, day.dayOfMonth)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun homeShortcut_opensNewInvoice() {
        val activity = launch()
        activity.click(R.id.newInvoiceButton)
        assertEquals(R.id.newInvoiceFragment, activity.destination())
    }

    @Test
    fun emptyToday_explainsHowToSeeOlderInvoices() {
        val activity = launch()
        activity.openInvoicesTab()
        waitUntil { activity.headerText(R.id.emptyText) == context.getString(R.string.invoice_list_empty_today) }
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.emptyText).visibility)
    }

    @Test
    fun archivedCustomerAndChangedProduct_leaveTheInvoiceAsSold() {
        val productId = addProduct("বালতি", 12_000, 9_000)
        val customerId = addCustomer("সালমা")
        runBlocking {
            container.invoiceRepository.createInvoice(
                NewInvoice(customerId, listOf(NewInvoiceLine(productId, "বালতি", "পিস", 2, 12_000, 9_000)), paidPaisa = 0),
            ).value().id
        }
        runBlocking {
            container.productRepository.update(productId, "বড় বালতি", 15_000, 9_000, "পিস", null).value()
            container.customerRepository.setActive(customerId, active = false).value()
        }

        val activity = launch()
        activity.openInvoicesTab()
        waitUntil { activity.rows(R.id.invoiceList).size == 1 }
        assertEquals("সালমা", activity.rows(R.id.invoiceList).single().text(R.id.invoiceCustomer))
        activity.rows(R.id.invoiceList).single().performClick()
        idle()
        waitUntil { activity.findViewById<View>(R.id.detailScroll).visibility == View.VISIBLE }
        assertEquals("কাস্টমার: সালমা", activity.text(R.id.customerText))
        val lines = activity.findViewById<android.view.ViewGroup>(R.id.linesContainer)
        assertEquals(1, lines.childCount)
        assertEquals("বালতি", lines.getChildAt(0).text(R.id.detailLineName))
        assertEquals("২ পিস × ৳১২০", lines.getChildAt(0).text(R.id.detailLineQuantity))
        assertEquals("মোট: ৳২৪০", activity.text(R.id.totalText))
    }

    @Test
    fun customerDetailInvoiceRow_opensTheInvoice_andPaymentTowardsItShowsThere() {
        val customerId = addCustomer("করিম")
        sale(customerId, price = 10_000, paid = 0)

        val activity = launch()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.customerListFragment
        idle()
        waitUntil { activity.rows(R.id.customerList).size == 1 }
        activity.rows(R.id.customerList).single().performClick()
        idle()
        waitUntil { activity.rows(R.id.detailList).any { it.findViewById<View>(R.id.historyRow) != null } }
        activity.rows(R.id.detailList).first { it.findViewById<View>(R.id.historyRow) != null }.performClick()
        idle()
        assertEquals(R.id.invoiceDetailFragment, activity.destination())

        waitUntil { activity.findViewById<View>(R.id.payButton).visibility == View.VISIBLE }
        activity.click(R.id.payButton)
        assertEquals(R.id.paymentFragment, activity.destination())
        waitUntil { activity.findViewById<View>(R.id.invoiceText).visibility == View.VISIBLE }
        activity.input(R.id.amountInput, "৪০")
        activity.click(R.id.saveButton)

        waitUntil { activity.destination() == R.id.invoiceDetailFragment }
        waitUntil { activity.findViewById<View>(R.id.laterPaymentsText).visibility == View.VISIBLE }
        assertEquals("পরে এই ইনভয়েসের জন্য জমা: ৳৪০", activity.text(R.id.laterPaymentsText))
        assertEquals(6_000L, runBlocking { container.customerRepository.getDue(customerId) })
        assertFalse(runBlocking { container.customerRepository.observePayments(customerId).first() }.isEmpty())
    }

    // --- helpers ---

    private fun addProduct(name: String, sale: Long, cost: Long): Long = runBlocking {
        container.productRepository.add(name, salePricePaisa = sale, costPricePaisa = cost, unit = "পিস").value()
    }

    private fun addCustomer(name: String): Long = runBlocking { container.customerRepository.add(name).value() }

    /** One line of [price] for [customerId] (null: walk-in, then paid must equal price). */
    private fun sale(customerId: Long?, price: Long, paid: Long, date: Long? = null): Long = runBlocking {
        container.invoiceRepository.createInvoice(
            NewInvoice(
                customerId = customerId,
                lines = listOf(NewInvoiceLine(null, "পণ্য", "পিস", 1, price, 0)),
                paidPaisa = paid,
                invoiceDate = date,
            ),
        ).value().id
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

    private fun MainActivity.openInvoicesTab() {
        findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.invoiceListFragment
        idle()
        assertEquals(R.id.invoiceListFragment, destination())
        waitUntil { rows(R.id.invoiceList).isNotEmpty() || findViewById<View>(R.id.emptyText)?.visibility == View.VISIBLE }
    }

    private fun MainActivity.navController(): NavController =
        (supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment).navController

    private fun MainActivity.destination(): Int? = navController().currentDestination?.id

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
