package com.chotodokan.app.data.repository

import androidx.room.withTransaction
import com.chotodokan.app.data.dao.CustomerDao
import com.chotodokan.app.data.dao.InvoiceDao
import com.chotodokan.app.data.dao.PaymentDao
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.entity.CustomerEntity
import com.chotodokan.app.data.entity.CustomerPaymentEntity
import com.chotodokan.app.data.entity.CustomerWithDue
import com.chotodokan.app.data.entity.PaymentWithStatus
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.domain.BanglaDigits
import com.chotodokan.app.domain.PhoneNumbers
import kotlinx.coroutines.flow.Flow

/**
 * Customers, their dues and payments (docs/03-database-schema.md §3.2-3.3).
 * Customers are archived, never deleted.
 */
class CustomerRepository(
    private val database: AppDatabase,
    private val customerDao: CustomerDao = database.customerDao(),
    private val paymentDao: PaymentDao = database.paymentDao(),
    private val invoiceDao: InvoiceDao = database.invoiceDao(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /**
     * Active customers whose name or phone contains [query] (blank = all), each with
     * their current due. Bengali digits in the query match the stored ASCII phone.
     */
    fun observeActiveWithDue(query: String = ""): Flow<List<CustomerWithDue>> {
        val trimmed = query.trim()
        val phoneDigits = BanglaDigits.toAscii(trimmed).filter { it in '0'..'9' }
        return customerDao.observeActiveWithDue(escapeLike(trimmed), escapeLike(phoneDigits))
    }

    /** Archived customers with their due, for the "সরানো কাস্টমার" list. */
    fun observeArchivedWithDue(): Flow<List<CustomerWithDue>> = customerDao.observeArchivedWithDue()

    fun observeWithDue(id: Long): Flow<CustomerWithDue?> = customerDao.observeWithDue(id)

    /** What customers owe in total (dues above zero only), for the home screen's মোট বাকি. */
    fun observeTotalDue(): Flow<Long> = customerDao.observeTotalDue()

    /** Payments newest first; payments on a cancelled invoice are marked voided (A9). */
    fun observePayments(customerId: Long): Flow<List<PaymentWithStatus>> =
        paymentDao.observeForCustomer(customerId)

    suspend fun getById(id: Long): CustomerEntity? = customerDao.getById(id)

    /** Current due in paisa, or null if the customer does not exist. */
    suspend fun getDue(id: Long): Long? = customerDao.getDue(id)

    /**
     * The most that may be paid now (Milestone 4): the customer's due, and for a payment towards
     * [invoiceId] also no more than is left on that invoice (its total − paid at the sale − earlier
     * payments towards it). Null when the customer or invoice does not exist; 0 or less means
     * nothing can be paid (for example a cancelled invoice).
     */
    suspend fun paymentLimit(customerId: Long, invoiceId: Long? = null): Long? {
        val due = customerDao.getDue(customerId) ?: return null
        if (invoiceId == null) return due
        val invoice = invoiceDao.getById(invoiceId) ?: return null
        if (invoice.customerId != customerId || invoice.status != InvoiceStatus.ACTIVE) return 0
        return minOf(due, invoiceRemaining(invoice.id, invoice.totalPaisa, invoice.paidPaisa))
    }

    /** Saves a new customer and returns their id. */
    suspend fun add(name: String, phone: String? = null, address: String? = null): WriteResult<Long> = safeWrite {
        validateName(name)?.let { return invalid(it) }
        val cleanPhone = PhoneNumbers.normalize(phone) ?: return invalid(InvalidReason.PHONE_INVALID)
        val now = clock()
        val id = customerDao.insert(
            CustomerEntity(
                name = name.trim(),
                phone = cleanPhone.ifEmpty { null },
                address = address.trimToNull(),
                createdAt = now,
                updatedAt = now,
            ),
        )
        WriteResult.Success(id)
    }

    suspend fun update(id: Long, name: String, phone: String?, address: String?): WriteResult<Unit> = safeWrite {
        validateName(name)?.let { return invalid(it) }
        val cleanPhone = PhoneNumbers.normalize(phone) ?: return invalid(InvalidReason.PHONE_INVALID)
        val existing = customerDao.getById(id) ?: return WriteResult.Failure(WriteError.NotFound)
        val changed = existing.copy(
            name = name.trim(),
            phone = cleanPhone.ifEmpty { null },
            address = address.trimToNull(),
            updatedAt = clock(),
        )
        if (customerDao.update(changed) == 0) return WriteResult.Failure(WriteError.NotFound)
        WriteResult.Success(Unit)
    }

    /** Archives ([active] = false) or restores a customer. Their invoices stay unchanged. */
    suspend fun setActive(id: Long, active: Boolean): WriteResult<Unit> = safeWrite {
        if (customerDao.setActive(id, active, clock()) == 0) return WriteResult.Failure(WriteError.NotFound)
        WriteResult.Success(Unit)
    }

    /**
     * Records a payment (টাকা জমা) and returns its id. The due is read and the payment
     * written in one transaction, so a payment can never exceed the due (rule 5).
     * [invoiceId], if given, must be an active invoice of the same customer.
     */
    suspend fun recordPayment(
        customerId: Long,
        amountPaisa: Long,
        paidAt: Long = clock(),
        invoiceId: Long? = null,
        note: String? = null,
    ): WriteResult<Long> = safeWrite {
        if (amountPaisa <= 0) return invalid(InvalidReason.PAYMENT_NOT_POSITIVE)
        database.withTransaction<WriteResult<Long>> {
            customerDao.getById(customerId) ?: return@withTransaction WriteResult.Failure(WriteError.NotFound)
            if (invoiceId != null) {
                val invoice = invoiceDao.getById(invoiceId)
                    ?: return@withTransaction WriteResult.Failure(WriteError.NotFound)
                if (invoice.customerId != customerId) {
                    return@withTransaction invalid(InvalidReason.PAYMENT_INVOICE_OF_OTHER_CUSTOMER)
                }
                if (invoice.status == InvoiceStatus.CANCELLED) {
                    return@withTransaction invalid(InvalidReason.PAYMENT_INVOICE_CANCELLED)
                }
                if (amountPaisa > invoiceRemaining(invoice.id, invoice.totalPaisa, invoice.paidPaisa)) {
                    return@withTransaction invalid(InvalidReason.PAYMENT_EXCEEDS_INVOICE_DUE)
                }
            }
            val due = customerDao.getDue(customerId) ?: 0L
            if (amountPaisa > due) return@withTransaction invalid(InvalidReason.PAYMENT_EXCEEDS_DUE)
            val id = paymentDao.insert(
                CustomerPaymentEntity(
                    customerId = customerId,
                    invoiceId = invoiceId,
                    amountPaisa = amountPaisa,
                    paidAt = paidAt,
                    note = note.trimToNull(),
                    createdAt = clock(),
                ),
            )
            WriteResult.Success(id)
        }
    }

    /** What is still unpaid on one invoice: total − paid at the sale − payments towards it. */
    private suspend fun invoiceRemaining(invoiceId: Long, totalPaisa: Long, paidPaisa: Long): Long =
        totalPaisa - paidPaisa - paymentDao.sumForInvoice(invoiceId)

    private fun validateName(name: String): InvalidReason? = when {
        name.isBlank() -> InvalidReason.NAME_EMPTY
        name.trim().length > MAX_NAME_LENGTH -> InvalidReason.NAME_TOO_LONG
        else -> null
    }
}
