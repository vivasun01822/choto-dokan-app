package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.chotodokan.app.data.entity.CustomerEntity
import com.chotodokan.app.data.entity.CustomerWithDue
import kotlinx.coroutines.flow.Flow

/** Customers are never deleted (rule 3): this DAO has no delete method. */
@Dao
interface CustomerDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(customer: CustomerEntity): Long

    /** Returns the number of rows changed (0 when the id does not exist). */
    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(customer: CustomerEntity): Int

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getById(id: Long): CustomerEntity?

    @Query("UPDATE customers SET is_active = :active, updated_at = :updatedAt WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean, updatedAt: Long): Int

    /**
     * Active customers whose name or phone contains the query, each with their due.
     * [escapedName] and [escapedPhone] are already LIKE-escaped; [escapedPhone] holds
     * ASCII digits (empty when the query has no digits, which matches every phone).
     */
    @Query(
        """
        SELECT c.*, ($DUE_EXPRESSION) AS due_paisa
        FROM customers c
        WHERE c.is_active = 1
          AND (c.name LIKE '%' || :escapedName || '%' ESCAPE '\'
               OR (:escapedPhone != '' AND c.phone LIKE '%' || :escapedPhone || '%' ESCAPE '\'))
        ORDER BY c.name COLLATE NOCASE, c.id
        """,
    )
    fun observeActiveWithDue(escapedName: String, escapedPhone: String): Flow<List<CustomerWithDue>>

    /** Archived customers, each with their due (a customer can be archived while still owing). */
    @Query(
        """
        SELECT c.*, ($DUE_EXPRESSION) AS due_paisa
        FROM customers c
        WHERE c.is_active = 0
        ORDER BY c.name COLLATE NOCASE, c.id
        """,
    )
    fun observeArchivedWithDue(): Flow<List<CustomerWithDue>>

    @Query("SELECT c.*, ($DUE_EXPRESSION) AS due_paisa FROM customers c WHERE c.id = :id")
    fun observeWithDue(id: Long): Flow<CustomerWithDue?>

    @Query("SELECT ($DUE_EXPRESSION) FROM customers c WHERE c.id = :id")
    suspend fun getDue(id: Long): Long?

    /**
     * মোট বাকি on the home screen (M8, A14): what customers owe the shop, the sum of every
     * customer's due that is above zero (archived customers included). Money the shop owes a
     * customer (a due below zero, rule 5) is not subtracted from what others owe.
     */
    @Query("SELECT COALESCE(SUM(MAX(($DUE_EXPRESSION), 0)), 0) FROM customers c")
    fun observeTotalDue(): Flow<Long>

    companion object {
        /**
         * Due of customer `c` in paisa (docs/03-database-schema.md §3.3 rule 5): what is unpaid on
         * their ACTIVE invoices, minus their payments. A payment made towards an invoice that was
         * later cancelled no longer counts (A9): the owner returns that money in person.
         */
        const val DUE_EXPRESSION = """
            COALESCE((SELECT SUM(i.total_paisa - i.paid_paisa) FROM invoices i
                      WHERE i.customer_id = c.id AND i.status = 'ACTIVE'), 0)
            - COALESCE((SELECT SUM(p.amount_paisa) FROM customer_payments p
                        LEFT JOIN invoices pi ON pi.id = p.invoice_id
                        WHERE p.customer_id = c.id
                          AND (p.invoice_id IS NULL OR pi.status = 'ACTIVE')), 0)
        """
    }
}
