package com.chotodokan.app.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.inMemoryDatabase
import com.chotodokan.app.data.value
import kotlinx.coroutines.flow.first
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
class CustomerRepositoryTest {

    private val db = inMemoryDatabase()
    private var now = 1_000L
    private val repository = CustomerRepository(db, clock = { now })
    private val invoices = InvoiceRepository(db, clock = { now }, zone = { ZoneOffset.UTC })

    @After
    fun tearDown() = db.close()

    private fun failure(result: WriteResult<*>): WriteError {
        assertTrue("Expected failure, got $result", result is WriteResult.Failure)
        return (result as WriteResult.Failure).error
    }

    /** Saves an invoice of [total] paisa with [paid] paid, for [customerId]. */
    private suspend fun sale(customerId: Long, total: Long, paid: Long): Long =
        invoices.createInvoice(
            NewInvoice(customerId, listOf(NewInvoiceLine(null, "বালতি", "পিস", 1, total, 0)), paidPaisa = paid),
        ).value().id

    @Test
    fun add_trimsAndNormalisesPhone() = runTest {
        val id = repository.add("  রহিম মিয়া ", " ০১৭১১-০০০০০০ ", "  বাজার রোড ").value()
        val saved = repository.getById(id)!!
        assertEquals("রহিম মিয়া", saved.name)
        assertEquals("01711000000", saved.phone)
        assertEquals("বাজার রোড", saved.address)
        assertEquals(true, saved.isActive)
    }

    @Test
    fun add_blankPhoneAndAddress_areNull() = runTest {
        val saved = repository.getById(repository.add("করিম", "  ", " ").value())!!
        assertNull(saved.phone)
        assertNull(saved.address)
    }

    @Test
    fun add_validation() = runTest {
        assertEquals(WriteError.Invalid(InvalidReason.NAME_EMPTY), failure(repository.add("   ")))
        assertEquals(WriteError.Invalid(InvalidReason.NAME_TOO_LONG), failure(repository.add("ক".repeat(101))))
        assertEquals(WriteError.Invalid(InvalidReason.PHONE_INVALID), failure(repository.add("করিম", "০১৭ক")))
        assertEquals(0, db.countRows("customers"))
    }

    @Test
    fun update_keepsCreatedAtAndSetsUpdatedAt() = runTest {
        val id = repository.add("করিম").value()
        now = 2_000
        repository.update(id, "করিম উদ্দিন", "01822000000", null).value()
        val saved = repository.getById(id)!!
        assertEquals("করিম উদ্দিন", saved.name)
        assertEquals(1_000, saved.createdAt)
        assertEquals(2_000, saved.updatedAt)
        assertEquals(WriteError.NotFound, failure(repository.update(999, "x", null, null)))
    }

    @Test
    fun archive_hidesFromListButKeepsInvoices() = runTest {
        val id = repository.add("রহিম").value()
        val invoiceId = sale(id, total = 10_000, paid = 0)
        repository.setActive(id, false).value()

        assertTrue(repository.observeActiveWithDue().first().isEmpty())
        assertEquals("রহিম", invoices.getWithItems(invoiceId)!!.invoice.customerNameSnapshot)
        assertEquals(10_000L, repository.getDue(id))
        assertEquals(WriteError.NotFound, failure(repository.setActive(999, false)))
    }

    @Test
    fun search_matchesNameOrPhoneWithBanglaDigits() = runTest {
        repository.add("রহিম", "01711000000").value()
        repository.add("করিম", "01822000000").value()

        assertEquals(listOf("রহিম"), repository.observeActiveWithDue("রহি").first().map { it.customer.name })
        assertEquals(listOf("করিম"), repository.observeActiveWithDue("০১৮২২").first().map { it.customer.name })
        assertEquals(2, repository.observeActiveWithDue("  ").first().size)
    }

    @Test
    fun search_treatsLikeWildcardsAsText() = runTest {
        repository.add("১০০% খাঁটি").value()
        repository.add("সাধারণ").value()
        assertEquals(listOf("১০০% খাঁটি"), repository.observeActiveWithDue("%").first().map { it.customer.name })
        assertTrue(repository.observeActiveWithDue("_").first().isEmpty())
    }

    @Test
    fun due_isActiveInvoicesMinusPayments() = runTest {
        val id = repository.add("রহিম").value()
        sale(id, total = 50_000, paid = 10_000) // due 400
        val cancelled = sale(id, total = 30_000, paid = 0)
        invoices.cancelInvoice(cancelled).value()
        repository.recordPayment(id, 15_000).value()

        assertEquals(25_000L, repository.getDue(id))
        assertEquals(25_000L, repository.observeActiveWithDue().first().single().duePaisa)
        assertEquals(25_000L, repository.observeTotalDue().first())
        assertNull(repository.getDue(999))
    }

    @Test
    fun cancellingAnInvoice_voidsItsPayments() = runTest {
        val id = repository.add("রহিম").value()
        val kept = sale(id, total = 20_000, paid = 0)
        val cancelled = sale(id, total = 10_000, paid = 2_000) // due 80
        repository.recordPayment(id, 3_000, invoiceId = cancelled).value()
        repository.recordPayment(id, 5_000, invoiceId = kept).value()
        assertEquals(20_000L, repository.getDue(id))

        val result = invoices.cancelInvoice(cancelled).value()

        // The cancelled sale and the 30 taka paid towards it stop counting; the 20 taka paid at
        // the sale and the 30 taka paid later are what the owner hands back.
        assertEquals(5_000L, result.refundPaisa)
        assertEquals(15_000L, repository.getDue(id))
        assertEquals(15_000L, repository.observeTotalDue().first())
        val payments = repository.observePayments(id).first()
        assertEquals(2, payments.size)
        assertEquals(listOf(cancelled), payments.filter { it.isVoided }.map { it.payment.invoiceId })
        // The freed-up due can be paid again with a new payment.
        repository.recordPayment(id, 15_000).value()
        assertEquals(0L, repository.getDue(id))
    }

    @Test
    fun payment_aboveDue_isRejected() = runTest {
        val id = repository.add("রহিম").value()
        sale(id, total = 10_000, paid = 0)

        assertEquals(WriteError.Invalid(InvalidReason.PAYMENT_EXCEEDS_DUE), failure(repository.recordPayment(id, 10_001)))
        repository.recordPayment(id, 10_000).value()
        assertEquals(0L, repository.getDue(id))
        assertEquals(WriteError.Invalid(InvalidReason.PAYMENT_EXCEEDS_DUE), failure(repository.recordPayment(id, 1)))
        assertEquals(1, db.countRows("customer_payments"))
    }

    @Test
    fun payment_mustBePositive() = runTest {
        val id = repository.add("রহিম").value()
        sale(id, total = 10_000, paid = 0)
        assertEquals(WriteError.Invalid(InvalidReason.PAYMENT_NOT_POSITIVE), failure(repository.recordPayment(id, 0)))
        assertEquals(WriteError.Invalid(InvalidReason.PAYMENT_NOT_POSITIVE), failure(repository.recordPayment(id, -5)))
    }

    @Test
    fun payment_forUnknownCustomer_isNotFound() = runTest {
        assertEquals(WriteError.NotFound, failure(repository.recordPayment(999, 100)))
    }

    @Test
    fun payment_linkedInvoiceMustBeTheCustomersActiveInvoice() = runTest {
        val rahim = repository.add("রহিম").value()
        val karim = repository.add("করিম").value()
        val rahimInvoice = sale(rahim, total = 10_000, paid = 0)
        val karimInvoice = sale(karim, total = 10_000, paid = 0)
        val cancelled = sale(rahim, total = 5_000, paid = 0)
        invoices.cancelInvoice(cancelled).value()

        assertEquals(
            WriteError.Invalid(InvalidReason.PAYMENT_INVOICE_OF_OTHER_CUSTOMER),
            failure(repository.recordPayment(rahim, 100, invoiceId = karimInvoice)),
        )
        assertEquals(
            WriteError.Invalid(InvalidReason.PAYMENT_INVOICE_CANCELLED),
            failure(repository.recordPayment(rahim, 100, invoiceId = cancelled)),
        )
        assertEquals(WriteError.NotFound, failure(repository.recordPayment(rahim, 100, invoiceId = 999)))

        val paymentId = repository.recordPayment(rahim, 4_000, paidAt = 5_000, invoiceId = rahimInvoice, note = " নগদ ").value()
        val listed = repository.observePayments(rahim).first().single()
        assertEquals(false, listed.isVoided)
        val payment = listed.payment
        assertEquals(paymentId, payment.id)
        assertEquals(rahimInvoice, payment.invoiceId)
        assertEquals(5_000, payment.paidAt)
        assertEquals("নগদ", payment.note)
    }

    @Test
    fun archivedList_showsArchivedCustomersWithTheirDue() = runTest {
        val rahim = repository.add("রহিম").value()
        repository.add("করিম").value()
        sale(rahim, total = 7_000, paid = 2_000)
        repository.setActive(rahim, active = false).value()

        val archived = repository.observeArchivedWithDue().first().single()
        assertEquals("রহিম", archived.customer.name)
        assertEquals(5_000L, archived.duePaisa)
        assertEquals(listOf("করিম"), repository.observeActiveWithDue().first().map { it.customer.name })

        repository.setActive(rahim, active = true).value()
        assertTrue(repository.observeArchivedWithDue().first().isEmpty())
    }

    @Test
    fun paymentLimit_isTheDue_orWhatIsLeftOnTheInvoice() = runTest {
        val id = repository.add("রহিম").value()
        val first = sale(id, total = 10_000, paid = 4_000) // 60 left
        sale(id, total = 20_000, paid = 0) // due 260 in all
        assertEquals(26_000L, repository.paymentLimit(id))
        assertEquals(6_000L, repository.paymentLimit(id, first))

        repository.recordPayment(id, 2_000, invoiceId = first).value()
        assertEquals(4_000L, repository.paymentLimit(id, first))
        assertEquals(24_000L, repository.paymentLimit(id))

        assertNull(repository.paymentLimit(999))
        assertNull(repository.paymentLimit(id, 999))
        invoices.cancelInvoice(first).value()
        assertEquals(0L, repository.paymentLimit(id, first))
    }

    @Test
    fun payment_towardsInvoice_cannotExceedWhatIsLeftOnIt() = runTest {
        val id = repository.add("রহিম").value()
        val small = sale(id, total = 5_000, paid = 1_000) // 40 left
        sale(id, total = 50_000, paid = 0)

        assertEquals(
            WriteError.Invalid(InvalidReason.PAYMENT_EXCEEDS_INVOICE_DUE),
            failure(repository.recordPayment(id, 4_001, invoiceId = small)),
        )
        repository.recordPayment(id, 4_000, invoiceId = small).value()
        assertEquals(
            WriteError.Invalid(InvalidReason.PAYMENT_EXCEEDS_INVOICE_DUE),
            failure(repository.recordPayment(id, 1, invoiceId = small)),
        )
        // A payment not tied to an invoice is still limited only by the due.
        repository.recordPayment(id, 50_000).value()
        assertEquals(0L, repository.getDue(id))
    }
}
