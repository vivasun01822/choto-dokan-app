package com.chotodokan.app.data.dao

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.assertSqliteError
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.entity.CalculationEntity
import com.chotodokan.app.data.entity.CustomerEntity
import com.chotodokan.app.data.entity.CustomerPaymentEntity
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.entity.ProductEntity
import com.chotodokan.app.data.inMemoryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Insert and query through every DAO, and foreign key enforcement (Milestone 2 tests). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class DaoTest {

    private val db = inMemoryDatabase()
    private val products = db.productDao()
    private val customers = db.customerDao()
    private val invoices = db.invoiceDao()
    private val payments = db.paymentDao()
    private val calculations = db.calculationDao()

    @After
    fun tearDown() = db.close()

    private fun product(name: String, active: Boolean = true) = ProductEntity(
        name = name, salePricePaisa = 12_000, costPricePaisa = 9_000, isActive = active, createdAt = 1, updatedAt = 1,
    )

    private fun customer(name: String, phone: String? = null) =
        CustomerEntity(name = name, phone = phone, createdAt = 1, updatedAt = 1)

    private fun invoice(number: String, customerId: Long?, total: Long = 10_000, paid: Long = 0) = InvoiceEntity(
        invoiceNumber = number, customerId = customerId, customerNameSnapshot = "x", customerPhoneSnapshot = null,
        invoiceDate = 1, subtotalPaisa = total, discountPaisa = 0, totalPaisa = total, paidPaisa = paid, createdAt = 1,
    )

    private fun item(invoiceId: Long, productId: Long? = null) = InvoiceItemEntity(
        invoiceId = invoiceId, productId = productId, productNameSnapshot = "বালতি", unitSnapshot = "পিস",
        quantity = 2, unitPricePaisa = 5_000, unitCostPaisa = 4_000, lineTotalPaisa = 10_000,
    )

    // ---- products ----

    @Test
    fun product_insertAndRead() = runTest {
        val id = products.insert(product("লাল বালতি"))
        val saved = products.getById(id)!!
        assertEquals("লাল বালতি", saved.name)
        assertEquals(12_000, saved.salePricePaisa)
        assertEquals(ProductEntity.DEFAULT_UNIT, saved.unit)
        assertEquals(true, saved.isActive)
        assertNull(saved.imageFile)
    }

    @Test
    fun product_searchFindsActiveOnly() = runTest {
        products.insert(product("লাল বালতি"))
        products.insert(product("নীল বালতি"))
        products.insert(product("মগ"))
        products.insert(product("পুরনো বালতি", active = false))

        assertEquals(listOf("নীল বালতি", "লাল বালতি"), products.observeActive("বালতি").first().map { it.name }.sorted())
        assertEquals(3, products.observeActive("").first().size)
        assertEquals(listOf("পুরনো বালতি"), products.observeArchived().first().map { it.name })
    }

    @Test
    fun product_archiveAndUpdate() = runTest {
        val id = products.insert(product("মগ"))
        assertEquals(1, products.setActive(id, false, updatedAt = 5))
        assertEquals(false, products.getById(id)!!.isActive)
        assertEquals(0, products.setActive(999, false, updatedAt = 5))

        assertEquals(1, products.update(products.getById(id)!!.copy(salePricePaisa = 1_500)))
        assertEquals(1_500, products.getById(id)!!.salePricePaisa)
        assertEquals(1, products.count())
    }

    // ---- customers, invoices, payments ----

    @Test
    fun invoice_withItems_insertAndRead() = runTest {
        val customerId = customers.insert(customer("রহিম", "01711000000"))
        val invoiceId = invoices.insertInvoice(invoice("2026-0001", customerId))
        invoices.insertItems(listOf(item(invoiceId), item(invoiceId, productId = 77)))

        val saved = invoices.getWithItems(invoiceId)!!
        assertEquals("2026-0001", saved.invoice.invoiceNumber)
        assertEquals(InvoiceStatus.ACTIVE, saved.invoice.status)
        assertEquals(2, saved.items.size)
        assertEquals(setOf(null, 77L), saved.items.map { it.productId }.toSet())
        assertEquals(listOf(invoiceId), invoices.observeForCustomer(customerId).first().map { it.id })
    }

    @Test
    fun invoiceNumber_isUnique() = runTest {
        invoices.insertInvoice(invoice("2026-0001", null))
        assertSqliteError { invoices.insertInvoice(invoice("2026-0001", null)) }
    }

    @Test
    fun maxSequence_isNumericAndPerYear() = runTest {
        assertNull(invoices.maxSequenceForYear("2026-%", 6))
        invoices.insertInvoice(invoice("2026-9999", null))
        invoices.insertInvoice(invoice("2026-10000", null))
        invoices.insertInvoice(invoice("2025-0500", null))
        assertEquals(10_000, invoices.maxSequenceForYear("2026-%", 6))
        assertEquals(500, invoices.maxSequenceForYear("2025-%", 6))
        assertNull(invoices.maxSequenceForYear("2027-%", 6))
    }

    @Test
    fun cancel_onlyChangesActiveInvoices() = runTest {
        val id = invoices.insertInvoice(invoice("2026-0001", null))
        assertEquals(1, invoices.cancel(id, cancelledAt = 50, reason = "ভুল"))
        assertEquals(0, invoices.cancel(id, cancelledAt = 60, reason = "আবার"))
        val saved = invoices.getById(id)!!
        assertEquals(InvoiceStatus.CANCELLED, saved.status)
        assertEquals(50L, saved.cancelledAt)
        assertEquals("ভুল", saved.cancelReason)
    }

    @Test
    fun customerDue_countsActiveInvoicesAndPayments() = runTest {
        val id = customers.insert(customer("করিম"))
        invoices.insertInvoice(invoice("2026-0001", id, total = 10_000, paid = 2_000)) // due 80
        val cancelled = invoices.insertInvoice(invoice("2026-0002", id, total = 50_000, paid = 0))
        invoices.cancel(cancelled, 1, null)
        payments.insert(CustomerPaymentEntity(customerId = id, amountPaisa = 3_000, paidAt = 1, createdAt = 1))

        assertEquals(5_000L, customers.getDue(id))
        assertEquals(5_000L, customers.observeWithDue(id).first()!!.duePaisa)
        assertEquals(5_000L, customers.observeTotalDue().first())
        assertNull(customers.getDue(999))
    }

    @Test
    fun customerSearch_byNameOrPhone() = runTest {
        customers.insert(customer("রহিম", "01711000000"))
        customers.insert(customer("করিম", "01822000000"))
        val archived = customers.insert(customer("রহিম পুরনো"))
        customers.setActive(archived, false, 2)

        assertEquals(listOf("রহিম"), customers.observeActiveWithDue("রহিম", "").first().map { it.customer.name })
        assertEquals(listOf("করিম"), customers.observeActiveWithDue("0182", "0182").first().map { it.customer.name })
        assertEquals(2, customers.observeActiveWithDue("", "").first().size)
    }

    @Test
    fun payments_insertAndReadNewestFirst() = runTest {
        val id = customers.insert(customer("রহিম"))
        payments.insert(CustomerPaymentEntity(customerId = id, amountPaisa = 100, paidAt = 10, createdAt = 10))
        payments.insert(CustomerPaymentEntity(customerId = id, amountPaisa = 200, paidAt = 20, createdAt = 20))
        val read = payments.observeForCustomer(id).first()
        assertEquals(listOf(200L, 100L), read.map { it.payment.amountPaisa })
        assertEquals(listOf(false, false), read.map { it.isVoided })
    }

    @Test
    fun paymentOnCancelledInvoice_isVoidedAndLeavesTheDue() = runTest {
        val id = customers.insert(customer("রহিম"))
        val kept = invoices.insertInvoice(invoice("2026-0001", customerId = id, total = 10_000))
        val cancelled = invoices.insertInvoice(invoice("2026-0002", customerId = id, total = 6_000))
        payments.insert(CustomerPaymentEntity(customerId = id, invoiceId = kept, amountPaisa = 1_000, paidAt = 10, createdAt = 10))
        payments.insert(CustomerPaymentEntity(customerId = id, invoiceId = cancelled, amountPaisa = 2_000, paidAt = 20, createdAt = 20))
        payments.insert(CustomerPaymentEntity(customerId = id, amountPaisa = 500, paidAt = 30, createdAt = 30))
        assertEquals(10_000L + 6_000 - 1_000 - 2_000 - 500, customers.getDue(id))
        assertEquals(2_000L, payments.sumForInvoice(cancelled))

        invoices.cancel(cancelled, cancelledAt = 40, reason = null)

        // Only the cancelled invoice and its own payment drop out; the row is kept.
        assertEquals(10_000L - 1_000 - 500, customers.getDue(id))
        assertEquals(3, db.countRows("customer_payments"))
        val read = payments.observeForCustomer(id).first().associate { it.payment.amountPaisa to it.isVoided }
        assertEquals(mapOf(500L to false, 2_000L to true, 1_000L to false), read)
    }

    // ---- foreign keys ----

    @Test
    fun foreignKey_invoiceNeedsExistingCustomer() = runTest {
        assertSqliteError { invoices.insertInvoice(invoice("2026-0001", customerId = 999)) }
        assertEquals(0, db.countRows("invoices"))
    }

    @Test
    fun foreignKey_itemNeedsExistingInvoice() = runTest {
        assertSqliteError { invoices.insertItems(listOf(item(invoiceId = 999))) }
        assertEquals(0, db.countRows("invoice_items"))
    }

    @Test
    fun foreignKey_paymentNeedsExistingCustomerAndInvoice() = runTest {
        assertSqliteError {
            payments.insert(CustomerPaymentEntity(customerId = 999, amountPaisa = 1, paidAt = 1, createdAt = 1))
        }
        val customerId = customers.insert(customer("রহিম"))
        assertSqliteError {
            payments.insert(
                CustomerPaymentEntity(customerId = customerId, invoiceId = 999, amountPaisa = 1, paidAt = 1, createdAt = 1),
            )
        }
        assertEquals(0, db.countRows("customer_payments"))
    }

    @Test
    fun foreignKey_itemProductIdIsNotEnforced() = runTest {
        // product_id is informational only, so history never depends on the product row.
        val invoiceId = invoices.insertInvoice(invoice("2026-0001", null))
        invoices.insertItems(listOf(item(invoiceId, productId = 12345)))
        assertEquals(1, db.countRows("invoice_items"))
    }

    @Test
    fun foreignKey_restrictBlocksDeletingReferencedRows() = runTest {
        val customerId = customers.insert(customer("রহিম"))
        val invoiceId = invoices.insertInvoice(invoice("2026-0001", customerId))
        invoices.insertItems(listOf(item(invoiceId)))
        val sql = db.openHelper.writableDatabase

        // Even raw SQL cannot remove a customer or invoice that other rows point to.
        assertSqliteError { sql.execSQL("DELETE FROM customers WHERE id = $customerId") }
        assertSqliteError { sql.execSQL("DELETE FROM invoices WHERE id = $invoiceId") }
        assertSqliteError { sql.execSQL("UPDATE invoices SET id = 500 WHERE id = $invoiceId") }
        assertEquals(1, db.countRows("customers"))
        assertEquals(1, db.countRows("invoices"))
    }

    // ---- calculations ----

    @Test
    fun calculations_insertReadAndClear() = runTest {
        calculations.insert(CalculationEntity(expression = "12 × 35", resultText = "420", createdAt = 1))
        calculations.insert(CalculationEntity(expression = "100 ÷ 4", resultText = "25", createdAt = 2))
        assertEquals(listOf("25", "420"), calculations.observeAll().first().map { it.resultText })
        assertEquals(2, calculations.clearAll())
        assertEquals(0, db.countRows("calculations"))
    }
}
