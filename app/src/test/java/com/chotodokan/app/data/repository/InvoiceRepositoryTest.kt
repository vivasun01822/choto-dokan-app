package com.chotodokan.app.data.repository

import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.dao.InvoiceDao
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.inMemoryDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.utcMillis
import com.chotodokan.app.data.value
import com.chotodokan.app.domain.invoice.InvoiceError
import com.chotodokan.app.domain.invoice.DateRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class InvoiceRepositoryTest {

    private val db = inMemoryDatabase()
    private val now = utcMillis(2026, 3, 10)
    private val clock = { now }
    private val products = ProductRepository(db.productDao(), ImageStore(ApplicationProvider.getApplicationContext()), clock)
    private val customers = CustomerRepository(db, clock = clock)
    private val repository = invoiceRepository(db.invoiceDao())

    private fun invoiceRepository(dao: InvoiceDao) =
        InvoiceRepository(db, invoiceDao = dao, clock = clock, zone = { ZoneOffset.UTC })

    @After
    fun tearDown() = db.close()

    private fun line(name: String = "বালতি", quantity: Int = 2, price: Long = 12_000, cost: Long = 9_000, productId: Long? = null) =
        NewInvoiceLine(productId, name, "পিস", quantity, price, cost)

    private fun walkIn(vararg lines: NewInvoiceLine, discount: Long = 0, date: Long? = null): NewInvoice {
        val subtotal = lines.sumOf { it.quantity * it.unitPricePaisa }
        return NewInvoice(customerId = null, lines = lines.toList(), discountPaisa = discount, paidPaisa = subtotal - discount, invoiceDate = date)
    }

    private fun failure(result: WriteResult<*>): WriteError {
        assertTrue("Expected failure, got $result", result is WriteResult.Failure)
        return (result as WriteResult.Failure).error
    }

    @Test
    fun create_savesInvoiceItemsAndTotals() = runTest {
        val customerId = customers.add("রহিম", "০১৭১১০০০০০০").value()
        val saved = repository.createInvoice(
            NewInvoice(
                customerId = customerId,
                lines = listOf(line(quantity = 3, price = 12_000, cost = 9_000), line("মগ", 2, 3_550, 2_500)),
                discountPaisa = 1_100,
                paidPaisa = 30_000,
                note = "  বাকি পরে দেবে  ",
            ),
        ).value()

        assertEquals("2026-0001", saved.invoiceNumber)
        val stored = repository.getWithItems(saved.id)!!
        with(stored.invoice) {
            assertEquals(customerId, this.customerId)
            assertEquals("রহিম", customerNameSnapshot)
            assertEquals("01711000000", customerPhoneSnapshot)
            assertEquals(43_100, subtotalPaisa)
            assertEquals(1_100, discountPaisa)
            assertEquals(42_000, totalPaisa)
            assertEquals(30_000, paidPaisa)
            assertEquals(InvoiceStatus.ACTIVE, status)
            assertEquals(now, invoiceDate)
            assertEquals("বাকি পরে দেবে", note)
        }
        assertEquals(listOf(36_000L, 7_100L), stored.items.map { it.lineTotalPaisa })
        assertEquals(listOf("বালতি", "মগ"), stored.items.map { it.productNameSnapshot })
        assertEquals(12_000L, customers.getDue(customerId))
    }

    @Test
    fun walkIn_getsGeneralCustomerName() = runTest {
        val saved = repository.createInvoice(walkIn(line())).value()
        val invoice = repository.getWithItems(saved.id)!!.invoice
        assertNull(invoice.customerId)
        assertEquals(InvoiceRepository.WALK_IN_CUSTOMER_NAME, invoice.customerNameSnapshot)
    }

    @Test
    fun walkIn_mustBeFullyPaid() = runTest {
        val draft = walkIn(line()).copy(paidPaisa = 1)
        assertEquals(WriteError.InvalidInvoice(InvoiceError.WALK_IN_NOT_FULLY_PAID), failure(repository.createInvoice(draft)))
        assertEquals(0, db.countRows("invoices"))
    }

    @Test
    fun discountAboveSubtotal_isRejectedAndNothingSaved() = runTest {
        val draft = NewInvoice(customerId = null, lines = listOf(line(quantity = 1, price = 100)), discountPaisa = 101, paidPaisa = 0)
        assertEquals(WriteError.InvalidInvoice(InvoiceError.DISCOUNT_EXCEEDS_SUBTOTAL), failure(repository.createInvoice(draft)))
        assertEquals(0, db.countRows("invoices"))
    }

    @Test
    fun blankLineName_isRejected() = runTest {
        assertEquals(WriteError.Invalid(InvalidReason.LINE_NAME_EMPTY), failure(repository.createInvoice(walkIn(line(name = "  ")))))
    }

    @Test
    fun unknownCustomer_isNotFound() = runTest {
        val draft = NewInvoice(customerId = 999, lines = listOf(line()), paidPaisa = 0)
        assertEquals(WriteError.NotFound, failure(repository.createInvoice(draft)))
        assertEquals(0, db.countRows("invoices"))
    }

    @Test
    fun numbers_areSequentialAndRestartEachYear() = runTest {
        val numbers = listOf(
            utcMillis(2026, 1, 1),
            utcMillis(2026, 6, 1),
            utcMillis(2026, 12, 31),
            utcMillis(2027, 1, 1),
            utcMillis(2027, 1, 2),
        ).map { date -> repository.createInvoice(walkIn(line(), date = date)).value().invoiceNumber }

        assertEquals(listOf("2026-0001", "2026-0002", "2026-0003", "2027-0001", "2027-0002"), numbers)
    }

    @Test
    fun numberYear_followsTheShopTimeZone() = runTest {
        // 31 Dec 2026, 20:00 UTC is already 1 Jan 2027 in Dhaka (UTC+6).
        val dhaka = InvoiceRepository(db, clock = clock, zone = { java.time.ZoneId.of("Asia/Dhaka") })
        val date = utcMillis(2026, 12, 31) + 20 * 60 * 60 * 1000L
        assertEquals("2027-0001", dhaka.createInvoice(walkIn(line(), date = date)).value().invoiceNumber)
    }

    @Test
    fun cancelledInvoices_keepTheirNumber() = runTest {
        val first = repository.createInvoice(walkIn(line())).value()
        repository.cancelInvoice(first.id, "ভুল").value()
        assertEquals("2026-0002", repository.createInvoice(walkIn(line())).value().invoiceNumber)
    }

    @Test
    fun productPriceChange_leavesOldInvoiceUnchanged() = runTest {
        val productId = products.add("লাল বালতি", salePricePaisa = 12_000, costPricePaisa = 9_000).value()
        val product = products.getById(productId)!!
        val saved = repository.createInvoice(
            walkIn(line(product.name, 1, product.salePricePaisa, product.costPricePaisa, productId)),
        ).value()

        products.update(productId, "বড় লাল বালতি", 15_000, 11_000, "সেট", null).value()
        products.setActive(productId, false).value()

        val item = repository.getWithItems(saved.id)!!.items.single()
        assertEquals("লাল বালতি", item.productNameSnapshot)
        assertEquals("পিস", item.unitSnapshot)
        assertEquals(12_000, item.unitPricePaisa)
        assertEquals(9_000, item.unitCostPaisa)
        assertEquals(12_000, item.lineTotalPaisa)
        assertEquals(productId, item.productId)
    }

    @Test
    fun failureWhileSavingItems_rollsBackTheInvoice() = runTest {
        val real = db.invoiceDao()
        val failing = object : InvoiceDao by real {
            override suspend fun insertItems(items: List<InvoiceItemEntity>): List<Long> =
                throw SQLiteException("simulated disk error")
        }

        val error = failure(invoiceRepository(failing).createInvoice(walkIn(line(), line("মগ"))))

        assertTrue(error is WriteError.Database)
        assertEquals(0, db.countRows("invoices"))
        assertEquals(0, db.countRows("invoice_items"))
        // The number was not used up: the next invoice still gets 0001.
        assertEquals("2026-0001", repository.createInvoice(walkIn(line())).value().invoiceNumber)
    }

    @Test
    fun fullStorage_isReportedAndRolledBack() = runTest {
        val real = db.invoiceDao()
        val failing = object : InvoiceDao by real {
            override suspend fun insertItems(items: List<InvoiceItemEntity>): List<Long> =
                throw SQLiteFullException("database or disk is full")
        }

        assertEquals(WriteError.StorageFull, failure(invoiceRepository(failing).createInvoice(walkIn(line()))))
        assertEquals(0, db.countRows("invoices"))
    }

    @Test
    fun cancel_marksInvoiceAndKeepsItems() = runTest {
        val customerId = customers.add("করিম").value()
        val saved = repository.createInvoice(NewInvoice(customerId, listOf(line()), paidPaisa = 4_000)).value()
        assertEquals(20_000L, customers.getDue(customerId))

        val cancelled = repository.cancelInvoice(saved.id, "  ফেরত দিয়েছে ").value()
        assertEquals(saved.id, cancelled.id)
        assertEquals(4_000L, cancelled.refundPaisa)

        val stored = repository.getWithItems(saved.id)!!
        assertEquals(InvoiceStatus.CANCELLED, stored.invoice.status)
        assertEquals(now, stored.invoice.cancelledAt)
        assertEquals("ফেরত দিয়েছে", stored.invoice.cancelReason)
        assertEquals(1, stored.items.size)
        assertEquals(24_000, stored.invoice.totalPaisa)
        // Cancelled invoices no longer count towards the due, but stay in the list.
        assertEquals(0L, customers.getDue(customerId))
        assertEquals(listOf(saved.id), repository.observeForCustomer(customerId).first().map { it.id })
    }

    @Test
    fun cancelTwice_isRejected() = runTest {
        val saved = repository.createInvoice(walkIn(line())).value()
        // A walk-in sale is paid in full, so all of it goes back.
        assertEquals(24_000L, repository.cancelInvoice(saved.id).value().refundPaisa)
        assertEquals(WriteError.Invalid(InvalidReason.INVOICE_ALREADY_CANCELLED), failure(repository.cancelInvoice(saved.id, "আবার")))
        assertNull(repository.getWithItems(saved.id)!!.invoice.cancelReason)
    }

    @Test
    fun cancelUnknown_isNotFound() = runTest {
        assertEquals(WriteError.NotFound, failure(repository.cancelInvoice(999)))
    }

    @Test
    fun cancelFailure_rollsBack() = runTest {
        val saved = repository.createInvoice(walkIn(line())).value()
        val real = db.invoiceDao()
        val failing = object : InvoiceDao by real {
            override suspend fun cancel(id: Long, cancelledAt: Long, reason: String?): Int {
                real.cancel(id, cancelledAt, reason)
                throw SQLiteException("simulated failure after the update")
            }
        }

        assertTrue(failure(invoiceRepository(failing).cancelInvoice(saved.id, "ভুল")) is WriteError.Database)
        assertEquals(InvoiceStatus.ACTIVE, repository.getWithItems(saved.id)!!.invoice.status)
    }

    @Test
    fun observeAll_newestFirst() = runTest {
        val older = repository.createInvoice(walkIn(line(), date = utcMillis(2026, 1, 1))).value()
        val newer = repository.createInvoice(walkIn(line(), date = utcMillis(2026, 2, 1))).value()
        assertEquals(listOf(newer.id, older.id), repository.observeAll().first().map { it.id })
        assertEquals(1, repository.observeWithItems(newer.id).first()!!.items.size)
    }

    // --- Milestone 5 reads ---

    @Test
    fun observeInRange_keepsOnlyInvoicesInTheRange_newestFirst_cancelledIncluded() = runTest {
        val jan = repository.createInvoice(walkIn(line(), date = utcMillis(2026, 1, 31))).value()
        val feb1 = repository.createInvoice(walkIn(line(), date = utcMillis(2026, 2, 1))).value()
        val feb2 = repository.createInvoice(walkIn(line(), date = utcMillis(2026, 2, 28))).value()
        val mar = repository.createInvoice(walkIn(line(), date = utcMillis(2026, 3, 1))).value()
        repository.cancelInvoice(feb2.id, "ভুল").value()

        val february = DateRange(utcMillis(2026, 2, 1), utcMillis(2026, 3, 1))
        assertEquals(listOf(feb2.id, feb1.id), repository.observeInRange(february).first().map { it.id })
        assertEquals(listOf(mar.id, feb2.id, feb1.id, jan.id), repository.observeInRange(null).first().map { it.id })
    }

    @Test
    fun observeDetail_showsLaterPaymentsAndRefund_andUpdatesLive() = runTest {
        val customerId = customers.add("রহিম").value()
        val saved = repository.createInvoice(
            NewInvoice(customerId = customerId, lines = listOf(line(quantity = 2, price = 12_000)), paidPaisa = 10_000),
        ).value()

        val before = repository.observeDetail(saved.id).first()!!
        assertEquals(14_000, before.unpaidAtSalePaisa)
        assertEquals(0, before.laterPaymentsPaisa)
        assertEquals(10_000, before.refundPaisa)

        customers.recordPayment(customerId, 4_000, invoiceId = saved.id).value()
        customers.recordPayment(customerId, 1_000).value() // not towards this invoice
        val after = repository.observeDetail(saved.id).first()!!
        assertEquals(4_000, after.laterPaymentsPaisa)
        assertEquals(14_000, after.refundPaisa)

        // The detail's refund is exactly what cancelling returns (A9).
        assertEquals(after.refundPaisa, repository.cancelInvoice(saved.id, "ফেরত").value().refundPaisa)
        val cancelled = repository.observeDetail(saved.id).first()!!
        assertTrue(cancelled.isCancelled)
        assertEquals("ফেরত", cancelled.invoice.cancelReason)
        assertEquals(14_000, cancelled.refundPaisa)
        assertEquals(1, cancelled.items.size)
    }

    @Test
    fun observeDetail_unknownInvoice_isNull() = runTest {
        assertNull(repository.observeDetail(404).first())
    }

    @Test
    fun cancelledInvoice_isExcludedFromTheDue_butStaysListed() = runTest {
        val customerId = customers.add("করিম").value()
        val saved = repository.createInvoice(
            NewInvoice(customerId = customerId, lines = listOf(line(quantity = 1, price = 50_000)), paidPaisa = 20_000),
        ).value()
        assertEquals(30_000L, customers.getDue(customerId))

        repository.cancelInvoice(saved.id, "ফেরত দিয়েছে").value()
        assertEquals(0L, customers.getDue(customerId))
        assertEquals(listOf(saved.id), repository.observeForCustomer(customerId).first().map { it.id })
        assertEquals(listOf(saved.id), repository.observeAll().first().map { it.id })
    }

    @Test
    fun archivedCustomer_keepsTheirNameOnOldInvoices() = runTest {
        val customerId = customers.add("সালমা").value()
        val saved = repository.createInvoice(
            NewInvoice(customerId = customerId, lines = listOf(line()), paidPaisa = 0),
        ).value()
        customers.setActive(customerId, active = false).value()

        assertEquals("সালমা", repository.observeDetail(saved.id).first()!!.invoice.customerNameSnapshot)
    }

    @Test
    fun concurrentCreates_getUniqueSequentialNumbers() = runTest {
        val numbers = withContext(Dispatchers.IO) {
            (1..20).map { async { repository.createInvoice(walkIn(line(quantity = 1))).value().invoiceNumber } }.awaitAll()
        }
        assertEquals((1..20).map { "2026-%04d".format(it) }.toSet(), numbers.toSet())
        assertEquals(20, db.countRows("invoices"))
    }
}
