package com.chotodokan.app.ui.report

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.directInMemoryDatabase
import com.chotodokan.app.data.repository.CustomerRepository
import com.chotodokan.app.data.repository.InvoiceRepository
import com.chotodokan.app.data.repository.NewInvoice
import com.chotodokan.app.data.repository.NewInvoiceLine
import com.chotodokan.app.data.repository.ReportRepository
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.report.DayRange
import com.chotodokan.app.domain.report.ReportPeriod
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** রিপোর্ট logic: the three periods, picked days, a loss, cancelled invoices and process death. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ReportViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val collectors = CoroutineScope(dispatcher + Job())
    private val store = ViewModelStore()
    private val zone = ZoneId.of("Asia/Dhaka")

    /** 17 December 2026, 14:00 in Dhaka. */
    private val today = LocalDate.of(2026, 12, 17)
    private val now = millis(today, 14)
    private lateinit var db: AppDatabase
    private lateinit var invoices: InvoiceRepository
    private lateinit var customers: CustomerRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        db = directInMemoryDatabase()
        invoices = InvoiceRepository(db, clock = { now }, zone = { zone })
        customers = CustomerRepository(db, clock = { now })
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    private fun millis(day: LocalDate, hour: Int) = ZonedDateTime.of(day.atTime(hour, 0), zone).toInstant().toEpochMilli()

    private fun open(handle: SavedStateHandle = SavedStateHandle()): ReportViewModel {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { ReportViewModel(ReportRepository(db), handle, clock = { now }, zone = { zone }) },
        )["report-${System.nanoTime()}", ReportViewModel::class.java]
        collectors.launch { viewModel.uiState.collect { } }
        return viewModel
    }

    private fun ReportViewModel.loaded(): ReportUiState {
        val deadline = System.currentTimeMillis() + 5_000
        while (uiState.value.isLoading && System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(5)
        }
        return uiState.value.also { assertFalse("still loading", it.isLoading) }
    }

    /**
     * Today: walk-in 2 × ৳120 (cost ৳90), and a ৳1,000 sale that was cancelled.
     * 3 days ago (14 Dec): রহিম 1 × ৳50 (cost ৳70, a loss), nothing paid.
     */
    private fun fixture() = runBlocking {
        val rahim = customers.add("রহিম").value()
        sale(null, millis(today, 10), price = 12_000, cost = 9_000, quantity = 2, paid = 24_000)
        val cancelled = sale(null, millis(today, 11), price = 100_000, cost = 70_000, quantity = 1, paid = 100_000)
        invoices.cancelInvoice(cancelled).value()
        sale(rahim, millis(today.minusDays(3), 12), price = 5_000, cost = 7_000, quantity = 1, paid = 0)
    }

    private suspend fun sale(customer: Long?, date: Long, price: Long, cost: Long, quantity: Int, paid: Long): Long =
        invoices.createInvoice(
            NewInvoice(customer, listOf(NewInvoiceLine(null, "বালতি", "পিস", quantity, price, cost)), paidPaisa = paid, invoiceDate = date),
        ).value().id

    @Test
    fun opensOnToday_withTodaysActiveInvoicesOnly() {
        fixture()
        val state = open().loaded()
        assertEquals(ReportPeriod.TODAY, state.period)
        assertEquals(DayRange(today, today), state.days)
        val rows = state.rows!!
        assertEquals("১", rows.invoiceCount)
        assertEquals("৳২৪০", rows.sales)
        assertEquals("৳০", rows.discount)
        assertEquals("৳১৮০", rows.cost)
        assertEquals("৳৬০", rows.profit)
        assertFalse(rows.isLoss)
        assertEquals("৳০", rows.duesCreated)
        assertEquals("১", rows.cancelledCount)
        assertFalse(rows.isEmpty)
        assertNotNull(state.loadMillis)
        assertNull(state.errorMessage)
    }

    @Test
    fun thisMonth_coversTheWholeMonth() {
        fixture()
        val viewModel = open()
        viewModel.onPeriodSelected(ReportPeriod.THIS_MONTH)
        val state = viewModel.loaded()
        assertEquals(DayRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), state.days)
        val rows = state.rows!!
        assertEquals("২", rows.invoiceCount)
        assertEquals("৳২৯০", rows.sales)
        assertEquals("৳২৫০", rows.cost)
        assertEquals("৳৪০", rows.profit)
        assertEquals("৳৫০", rows.duesCreated)
    }

    @Test
    fun customDays_startOnTheFirstOfTheMonth_andMoveTogether() {
        fixture()
        val viewModel = open()
        viewModel.onPeriodSelected(ReportPeriod.CUSTOM)
        assertEquals(DayRange(LocalDate.of(2026, 12, 1), today), viewModel.loaded().days)

        // A start after the end moves the end along; an end before the start moves the start.
        viewModel.onEndPicked(LocalDate.of(2026, 12, 10))
        viewModel.onStartPicked(LocalDate.of(2026, 12, 14))
        var state = viewModel.loaded()
        assertEquals(DayRange(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 14)), state.days)
        assertEquals("১", state.rows!!.invoiceCount)
        assertEquals("৳২০", state.rows!!.profit)
        assertTrue("selling below cost is a loss", state.rows!!.isLoss)
        assertNull(state.rows!!.cancelledCount)

        viewModel.onEndPicked(LocalDate.of(2026, 12, 13))
        state = viewModel.loaded()
        assertEquals(DayRange(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 13)), state.days)
        assertTrue(state.rows!!.isEmpty)
        assertEquals("০", state.rows!!.invoiceCount)
    }

    @Test
    fun theChosenPeriodAndDays_surviveProcessDeath() {
        fixture()
        val handle = SavedStateHandle()
        val first = open(handle)
        first.onStartPicked(LocalDate.of(2026, 12, 14))
        first.onEndPicked(LocalDate.of(2026, 12, 15))
        assertEquals(ReportPeriod.CUSTOM, first.loaded().period)

        val restored = open(SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) }))
        val state = restored.loaded()
        assertEquals(ReportPeriod.CUSTOM, state.period)
        assertEquals(DayRange(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15)), state.days)
        assertEquals("৳৫০", state.rows!!.sales)

        // Switching to আজ and back keeps the picked days.
        restored.onPeriodSelected(ReportPeriod.TODAY)
        restored.onPeriodSelected(ReportPeriod.CUSTOM)
        assertEquals(DayRange(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 15)), restored.loaded().customDays)
    }

    @Test
    fun counts_useBengaliDigitsAndGrouping() {
        assertEquals("৫,০০১", ReportViewModel.countText(5_001))
        assertEquals("১,২৩,৪৫৬", ReportViewModel.countText(123_456))
        assertEquals("১৭/১২/২০২৬", ReportViewModel.dayText(today))
    }
}
