package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.chotodokan.app.data.entity.CustomerPaymentEntity
import com.chotodokan.app.data.entity.PaymentWithStatus
import kotlinx.coroutines.flow.Flow

/** Payments are never deleted or edited (rule 3): insert and read only. */
@Dao
interface PaymentDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(payment: CustomerPaymentEntity): Long

    /**
     * A customer's payments, newest first. Payments made towards an invoice that was later
     * cancelled are kept and marked [PaymentWithStatus.isVoided]; they no longer reduce the due (A9).
     */
    @Query(
        """
        SELECT p.*, (pi.status IS NOT NULL AND pi.status != 'ACTIVE') AS is_voided
        FROM customer_payments p
        LEFT JOIN invoices pi ON pi.id = p.invoice_id
        WHERE p.customer_id = :customerId
        ORDER BY p.paid_at DESC, p.id DESC
        """,
    )
    fun observeForCustomer(customerId: Long): Flow<List<PaymentWithStatus>>

    /** Sum of the payments made towards one invoice. */
    @Query("SELECT COALESCE(SUM(amount_paisa), 0) FROM customer_payments WHERE invoice_id = :invoiceId")
    suspend fun sumForInvoice(invoiceId: Long): Long

    /** Live sum of the payments made towards one invoice (ইনভয়েস বিস্তারিত, M5). */
    @Query("SELECT COALESCE(SUM(amount_paisa), 0) FROM customer_payments WHERE invoice_id = :invoiceId")
    fun observeSumForInvoice(invoiceId: Long): Flow<Long>

    @Query("SELECT * FROM customer_payments WHERE id = :id")
    suspend fun getById(id: Long): CustomerPaymentEntity?
}
