package com.chotodokan.app.data.repository

import androidx.room.withTransaction
import com.chotodokan.app.data.dao.CustomerDao
import com.chotodokan.app.data.dao.InvoiceDao
import com.chotodokan.app.data.dao.PaymentDao
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceStatus
import com.chotodokan.app.data.entity.InvoiceWithItems
import com.chotodokan.app.domain.invoice.InvoiceCalculation
import com.chotodokan.app.domain.invoice.InvoiceCalculator
import com.chotodokan.app.domain.invoice.InvoiceLineInput
import com.chotodokan.app.domain.invoice.InvoiceNumbers
import com.chotodokan.app.domain.invoice.DateRange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

/** One line of a new invoice. Name, unit and prices become the line's permanent snapshot. */
data class NewInvoiceLine(
    /** The product this line came from, for information only; null for a typed-in line. */
    val productId: Long?,
    val name: String,
    val unit: String,
    val quantity: Int,
    /** Sale price used on this invoice; may differ from the product's price (A8). */
    val unitPricePaisa: Long,
    /** The product's cost price at the time of sale. */
    val unitCostPaisa: Long,
)

/** A new invoice as entered. A null [customerId] means a walk-in customer (সাধারণ ক্রেতা). */
data class NewInvoice(
    val customerId: Long?,
    val lines: List<NewInvoiceLine>,
    val discountPaisa: Long = 0,
    val paidPaisa: Long,
    val note: String? = null,
    /** Date of sale; null = now. */
    val invoiceDate: Long? = null,
)

data class SavedInvoice(val id: Long, val invoiceNumber: String)

/**
 * Result of cancelling an invoice. [refundPaisa] is the money the owner should hand back:
 * what was paid at the sale plus later payments made towards this invoice (A3, A9).
 */
data class CancelledInvoice(val id: Long, val refundPaisa: Long)

/**
 * An invoice with its lines and the payments made towards it after the sale (ইনভয়েস বিস্তারিত, M5).
 * All amounts are paisa and come from the invoice's own snapshot columns.
 */
data class InvoiceDetail(
    val invoice: InvoiceEntity,
    val items: List<InvoiceItemEntity>,
    /** Σ later payments (টাকা জমা) linked to this invoice. Void once the invoice is cancelled (A9). */
    val laterPaymentsPaisa: Long,
) {
    val isCancelled: Boolean get() = invoice.status == InvoiceStatus.CANCELLED

    /** What was left unpaid when the invoice was made: total − paid at the sale. */
    val unpaidAtSalePaisa: Long get() = invoice.totalPaisa - invoice.paidPaisa

    /**
     * Money to hand back when this invoice is (or was) cancelled: paid at the sale plus later
     * payments towards it (rule 2, A3, A9). The same amount [InvoiceRepository.cancelInvoice] returns.
     */
    val refundPaisa: Long get() = invoice.paidPaisa + laterPaymentsPaisa
}

/**
 * Creates, cancels and reads invoices (docs/03-database-schema.md §3.3 rules 1-4).
 * Invoices are never deleted or edited; a mistake is fixed by cancelling and creating a new one (A4).
 */
class InvoiceRepository(
    private val database: AppDatabase,
    private val invoiceDao: InvoiceDao = database.invoiceDao(),
    private val customerDao: CustomerDao = database.customerDao(),
    private val paymentDao: PaymentDao = database.paymentDao(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

    fun observeAll(): Flow<List<InvoiceEntity>> = invoiceDao.observeAll()

    /** Invoices dated within [range], newest first; all invoices when [range] is null. */
    fun observeInRange(range: DateRange?): Flow<List<InvoiceEntity>> =
        if (range == null) invoiceDao.observeAll() else invoiceDao.observeInRange(range.fromInclusive, range.toExclusive)

    fun observeForCustomer(customerId: Long): Flow<List<InvoiceEntity>> = invoiceDao.observeForCustomer(customerId)

    /** One invoice with its lines and later payments; null when it does not exist. Updates live. */
    fun observeDetail(id: Long): Flow<InvoiceDetail?> =
        combine(observeWithItems(id), paymentDao.observeSumForInvoice(id)) { withItems, later ->
            withItems?.let { InvoiceDetail(it.invoice, it.items, later) }
        }

    fun observeWithItems(id: Long): Flow<InvoiceWithItems?> = invoiceDao.observeWithItems(id).map { it?.sortedItems() }

    suspend fun getWithItems(id: Long): InvoiceWithItems? = invoiceDao.getWithItems(id)?.sortedItems()

    /**
     * Validates the invoice, computes its totals with [InvoiceCalculator], gives it the next
     * number of its year and saves the invoice and all its lines in one transaction.
     * If any step fails, nothing is saved.
     */
    suspend fun createInvoice(draft: NewInvoice): WriteResult<SavedInvoice> = safeWrite {
        val calculation = InvoiceCalculator.calculate(
            lines = draft.lines.map { InvoiceLineInput(it.quantity, it.unitPricePaisa, it.unitCostPaisa) },
            discountPaisa = draft.discountPaisa,
            paidPaisa = draft.paidPaisa,
            isWalkIn = draft.customerId == null,
        )
        val totals = when (calculation) {
            is InvoiceCalculation.Invalid -> return WriteResult.Failure(WriteError.InvalidInvoice(calculation.error))
            is InvoiceCalculation.Valid -> calculation.totals
        }
        if (draft.lines.any { it.name.isBlank() }) return invalid(InvalidReason.LINE_NAME_EMPTY)
        if (draft.lines.any { it.unit.isBlank() }) return invalid(InvalidReason.UNIT_EMPTY)

        database.withTransaction<WriteResult<SavedInvoice>> {
            val customer = draft.customerId?.let { id ->
                customerDao.getById(id) ?: return@withTransaction WriteResult.Failure(WriteError.NotFound)
            }
            val now = clock()
            val invoiceDate = draft.invoiceDate ?: now
            val year = Instant.ofEpochMilli(invoiceDate).atZone(zone()).year
            val number = InvoiceNumbers.next(
                year = year,
                maxSequenceThisYear = invoiceDao.maxSequenceForYear(
                    yearPattern = InvoiceNumbers.likePatternForYear(year),
                    sequenceStart = InvoiceNumbers.SQL_SEQUENCE_START,
                ),
            )
            val invoiceId = invoiceDao.insertInvoice(
                InvoiceEntity(
                    invoiceNumber = number,
                    customerId = customer?.id,
                    customerNameSnapshot = customer?.name ?: WALK_IN_CUSTOMER_NAME,
                    customerPhoneSnapshot = customer?.phone,
                    invoiceDate = invoiceDate,
                    subtotalPaisa = totals.subtotalPaisa,
                    discountPaisa = totals.discountPaisa,
                    totalPaisa = totals.totalPaisa,
                    paidPaisa = totals.paidPaisa,
                    status = InvoiceStatus.ACTIVE,
                    note = draft.note.trimToNull(),
                    createdAt = now,
                ),
            )
            invoiceDao.insertItems(
                draft.lines.mapIndexed { index, line ->
                    InvoiceItemEntity(
                        invoiceId = invoiceId,
                        productId = line.productId,
                        productNameSnapshot = line.name.trim(),
                        unitSnapshot = line.unit.trim(),
                        quantity = line.quantity,
                        unitPricePaisa = line.unitPricePaisa,
                        unitCostPaisa = line.unitCostPaisa,
                        lineTotalPaisa = totals.lineTotalsPaisa[index],
                    )
                },
            )
            WriteResult.Success(SavedInvoice(invoiceId, number))
        }
    }

    /**
     * Cancels an active invoice in one transaction (rule 2). The invoice, its lines and any
     * payments towards it stay in the database; from now on none of them count in dues and
     * reports (A9). Returns the amount the owner should hand back.
     */
    suspend fun cancelInvoice(id: Long, reason: String? = null): WriteResult<CancelledInvoice> = safeWrite {
        database.withTransaction<WriteResult<CancelledInvoice>> {
            val invoice = invoiceDao.getById(id) ?: return@withTransaction WriteResult.Failure(WriteError.NotFound)
            if (invoice.status != InvoiceStatus.ACTIVE ||
                invoiceDao.cancel(id, clock(), reason.trimToNull()) != 1
            ) {
                return@withTransaction invalid(InvalidReason.INVOICE_ALREADY_CANCELLED)
            }
            val refund = Math.addExact(invoice.paidPaisa, paymentDao.sumForInvoice(id))
            WriteResult.Success(CancelledInvoice(id, refund))
        }
    }

    private fun InvoiceWithItems.sortedItems() = copy(items = items.sortedBy { it.id })

    companion object {
        /** Name saved on invoices without a customer. Stored data, not a UI label. */
        const val WALK_IN_CUSTOMER_NAME = "সাধারণ ক্রেতা"
    }
}
