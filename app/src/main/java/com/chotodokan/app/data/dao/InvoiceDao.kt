package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.chotodokan.app.data.entity.InvoiceEntity
import com.chotodokan.app.data.entity.InvoiceItemEntity
import com.chotodokan.app.data.entity.InvoiceWithItems
import kotlinx.coroutines.flow.Flow

/**
 * Invoices and their items. Invoices are never deleted and never edited, apart from
 * [cancel] (rules 2 and 3): this DAO has no delete and no general update method.
 * Writes are called by `InvoiceRepository` inside one transaction.
 */
@Dao
interface InvoiceDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertInvoice(invoice: InvoiceEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<InvoiceItemEntity>): List<Long>

    /**
     * Highest sequence number used in the year matching [yearPattern] (for example "2026-%"),
     * or null. Compared as a number so that 10000 sorts after 9999.
     */
    @Query(
        """
        SELECT MAX(CAST(SUBSTR(invoice_number, :sequenceStart) AS INTEGER))
        FROM invoices WHERE invoice_number LIKE :yearPattern
        """,
    )
    suspend fun maxSequenceForYear(yearPattern: String, sequenceStart: Int): Int?

    /** Cancels an ACTIVE invoice. Returns 1 if it was cancelled, 0 otherwise. */
    @Query(
        """
        UPDATE invoices SET status = 'CANCELLED', cancelled_at = :cancelledAt, cancel_reason = :reason
        WHERE id = :id AND status = 'ACTIVE'
        """,
    )
    suspend fun cancel(id: Long, cancelledAt: Long, reason: String?): Int

    @Query("SELECT * FROM invoices WHERE id = :id")
    suspend fun getById(id: Long): InvoiceEntity?

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id")
    suspend fun getWithItems(id: Long): InvoiceWithItems?

    @Transaction
    @Query("SELECT * FROM invoices WHERE id = :id")
    fun observeWithItems(id: Long): Flow<InvoiceWithItems?>

    @Query("SELECT * FROM invoices ORDER BY invoice_date DESC, id DESC")
    fun observeAll(): Flow<List<InvoiceEntity>>

    /** Invoices dated in [fromInclusive, toExclusive), newest first (the আজ / এই মাস filters, M5). */
    @Query(
        """
        SELECT * FROM invoices
        WHERE invoice_date >= :fromInclusive AND invoice_date < :toExclusive
        ORDER BY invoice_date DESC, id DESC
        """,
    )
    fun observeInRange(fromInclusive: Long, toExclusive: Long): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoices WHERE customer_id = :customerId ORDER BY invoice_date DESC, id DESC")
    fun observeForCustomer(customerId: Long): Flow<List<InvoiceEntity>>

    @Query("SELECT * FROM invoice_items WHERE invoice_id = :invoiceId ORDER BY id")
    suspend fun getItems(invoiceId: Long): List<InvoiceItemEntity>
}
