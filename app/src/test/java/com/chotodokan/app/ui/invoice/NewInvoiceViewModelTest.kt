package com.chotodokan.app.ui.invoice

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.directInMemoryDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.invoice.InvoiceAmountError
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** নতুন ইনভয়েস logic: lines, live totals, validation, walk-in rule, saving and process death. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class NewInvoiceViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private lateinit var db: AppDatabase
    private lateinit var products: ProductRepository
    private lateinit var customers: CustomerRepository
    private lateinit var invoices: InvoiceRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = directInMemoryDatabase()
        products = ProductRepository(db.productDao(), ImageStore(context, dispatcher))
        customers = CustomerRepository(db)
        invoices = InvoiceRepository(db)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    private class Screen(val viewModel: NewInvoiceViewModel, val events: MutableList<NewInvoiceEvent>) {
        val state get() = viewModel.uiState.value
    }

    private fun open(handle: SavedStateHandle = SavedStateHandle()): Screen {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { NewInvoiceViewModel(invoices, products, customers, handle) },
        )["new-${System.nanoTime()}", NewInvoiceViewModel::class.java]
        val events = mutableListOf<NewInvoiceEvent>()
        collectors.launch { viewModel.events.collect { events += it } }
        return Screen(viewModel, events)
    }

    private fun addProduct(name: String, sale: Long, cost: Long, unit: String = "পিস"): Long = runBlocking {
        products.add(name, salePricePaisa = sale, costPricePaisa = cost, unit = unit).value()
    }

    private fun addCustomer(name: String): Long = runBlocking { customers.add(name).value() }

    @Test
    fun startsAsWalkIn_withNothingEntered() {
        val screen = open()
        assertTrue(screen.state.isWalkIn)
        assertTrue(screen.state.lines.isEmpty())
        assertFalse(screen.state.hasChanges)
        assertEquals("৳০", screen.state.summary!!.total)
    }

    @Test
    fun pickingAProduct_addsALine_andTotalsUpdateLive() {
        val bucket = addProduct("বালতি", 12_050, 9_000)
        val screen = open()

        screen.viewModel.onProductPicked(bucket)
        screen.viewModel.onProductPicked(bucket)

        val line = screen.state.lines.single()
        assertEquals("বালতি", line.name)
        assertEquals("২", line.quantityText)
        assertEquals("৳২৪১", line.lineTotalText)
        assertEquals("৳১২০.৫০", line.unitPriceText)
        assertNull(line.belowCostText)
        assertEquals("৳২৪১", screen.state.summary!!.total)
        assertTrue(screen.state.hasChanges)
    }

    @Test
    fun quantityAndPriceDialogs_validateAndApply() {
        val bucket = addProduct("বালতি", 12_000, 9_000)
        val screen = open()
        screen.viewModel.onProductPicked(bucket)

        assertEquals(R.string.invoice_quantity_invalid, screen.viewModel.onQuantityEntered(0, "১.৫"))
        assertEquals(R.string.invoice_quantity_out_of_range, screen.viewModel.onQuantityEntered(0, "0"))
        assertNull(screen.viewModel.onQuantityEntered(0, "১০"))
        assertEquals("১০", screen.state.lines.single().quantityText)

        assertEquals(R.string.invoice_price_empty, screen.viewModel.onPriceEntered(0, ""))
        assertEquals(R.string.invoice_error_amount_invalid, screen.viewModel.onPriceEntered(0, "1.234"))
        assertNull(screen.viewModel.onPriceEntered(0, "৮৫"))
        val line = screen.state.lines.single()
        assertEquals("৳৮৫", line.unitPriceText)
        assertEquals("৳৯০", line.belowCostText)
        assertEquals("৳৮৫০", screen.state.summary!!.total)

        // The product's own price is unchanged (A8).
        assertEquals(12_000, runBlocking { products.getById(bucket)!!.salePricePaisa })
    }

    @Test
    fun minusStopsAtOne_andRemoveDropsTheLine() {
        val bucket = addProduct("বালতি", 12_000, 9_000)
        val screen = open()
        screen.viewModel.onProductPicked(bucket)
        assertFalse(screen.state.lines.single().canDecrement)
        screen.viewModel.onDecrement(0)
        assertEquals("১", screen.state.lines.single().quantityText)
        screen.viewModel.onIncrement(0)
        assertTrue(screen.state.lines.single().canDecrement)
        screen.viewModel.onRemove(0)
        assertTrue(screen.state.lines.isEmpty())
    }

    @Test
    fun walkIn_savesFullyPaid() {
        val bucket = addProduct("বালতি", 12_000, 9_000)
        val screen = open()
        screen.viewModel.onProductPicked(bucket)
        screen.viewModel.onPaidChanged("10") // ignored for a walk-in

        screen.viewModel.onSaveClicked()

        val saved = screen.events.filterIsInstance<NewInvoiceEvent.Saved>().single()
        val invoice = runBlocking { invoices.getWithItems(saved.invoiceId)!!.invoice }
        assertNull(invoice.customerId)
        assertEquals(InvoiceRepository.WALK_IN_CUSTOMER_NAME, invoice.customerNameSnapshot)
        assertEquals(12_000, invoice.totalPaisa)
        assertEquals(12_000, invoice.paidPaisa)
    }

    @Test
    fun savedCustomer_mustTypePaid_thenSavesWithDue() {
        val bucket = addProduct("বালতি", 12_000, 9_000)
        val customerId = addCustomer("রহিম")
        val screen = open()
        screen.viewModel.onCustomerPicked(customerId)
        assertEquals("রহিম", screen.state.customerName)
        screen.viewModel.onProductPicked(bucket)
        screen.viewModel.onIncrement(0)

        screen.viewModel.onSaveClicked()
        assertEquals(InvoiceAmountError.EMPTY, screen.state.errors.paid)
        assertEquals(0, db.countRows("invoices"))

        screen.viewModel.onDiscountChanged("20")
        screen.viewModel.onPaidChanged("২৫০")
        assertEquals(InvoiceAmountError.PAID_EXCEEDS_TOTAL, screen.state.errors.paid)

        screen.viewModel.onPaidChanged("100")
        assertNull(screen.state.errors.paid)
        assertEquals("৳১২০", screen.state.summary!!.due)
        screen.viewModel.onSaveClicked()

        val saved = screen.events.filterIsInstance<NewInvoiceEvent.Saved>().single()
        val invoice = runBlocking { invoices.getWithItems(saved.invoiceId)!!.invoice }
        assertEquals(customerId, invoice.customerId)
        assertEquals(24_000, invoice.subtotalPaisa)
        assertEquals(2_000, invoice.discountPaisa)
        assertEquals(22_000, invoice.totalPaisa)
        assertEquals(10_000, invoice.paidPaisa)
        assertEquals(12_000L, runBlocking { customers.getDue(customerId) })
        assertTrue(screen.state.isSaving)
    }

    @Test
    fun noLines_isReported_andNothingSaved() {
        val screen = open()
        screen.viewModel.onSaveClicked()
        assertTrue(screen.state.errors.noLines)
        assertEquals(0, db.countRows("invoices"))
        assertTrue(screen.events.isEmpty())
    }

    @Test
    fun fullPaidButton_fillsTheTotal() {
        val bucket = addProduct("বালতি", 12_050, 9_000)
        val screen = open()
        screen.viewModel.onCustomerPicked(addCustomer("রহিম"))
        screen.viewModel.onProductPicked(bucket)
        screen.viewModel.onDiscountChanged("0.50")

        screen.viewModel.onFullPaidClicked()

        assertEquals(NewInvoiceEvent.FillPaid("১২০"), screen.events.last())
    }

    @Test
    fun walkInChosenAgain_clearsTheCustomer() {
        val screen = open()
        screen.viewModel.onCustomerPicked(addCustomer("রহিম"))
        assertFalse(screen.state.isWalkIn)
        screen.viewModel.onCustomerPicked(NewInvoiceViewModel.WALK_IN)
        assertTrue(screen.state.isWalkIn)
    }

    @Test
    fun draftSurvivesProcessDeath() {
        val bucket = addProduct("বালতি", 12_000, 9_000)
        val mug = addProduct("মগ", 5_000, 3_000)
        val customerId = addCustomer("রহিম")
        val handle = SavedStateHandle()
        val first = open(handle)
        first.viewModel.onCustomerPicked(customerId)
        first.viewModel.onProductPicked(bucket)
        first.viewModel.onProductPicked(mug)
        first.viewModel.onQuantityEntered(1, "3")
        first.viewModel.onPriceEntered(0, "110")
        first.viewModel.onDiscountChanged("5")
        first.viewModel.onPaidChanged("50")

        // A new view model on the same saved state, as after the process was killed.
        val restored = open(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))

        assertEquals(first.state.lines, restored.state.lines)
        assertEquals("রহিম", restored.state.customerName)
        assertEquals(first.state.summary, restored.state.summary)
        assertEquals("৳২৫৫", restored.state.summary!!.total)
        assertEquals("৳২০৫", restored.state.summary!!.due)
    }

    @Test
    fun productLaterRenamedOrRepriced_leavesTheDraftLineAsPicked() {
        val bucket = addProduct("বালতি", 12_000, 9_000)
        val screen = open()
        screen.viewModel.onProductPicked(bucket)
        runBlocking { products.update(bucket, "বড় বালতি", 15_000, 9_000, "পিস", null).value() }

        assertEquals("বালতি", screen.state.lines.single().name)
        assertEquals("৳১২০", screen.state.lines.single().unitPriceText)
    }

    @Test
    fun unknownProduct_showsMessage() {
        val screen = open()
        screen.viewModel.onProductPicked(404)
        assertEquals(NewInvoiceEvent.ShowMessage(R.string.product_not_found), screen.events.single())
        assertTrue(screen.state.lines.isEmpty())
    }
}
