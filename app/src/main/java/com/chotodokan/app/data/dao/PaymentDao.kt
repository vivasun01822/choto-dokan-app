package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.chotodokan.app.data.entity.CustomerPaymentEntity
import kotlinx.coroutines.flow.Flow

/** Payments are never deleted or edited (rule 3): insert and read only. */
@Dao
interface PaymentDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(payment: CustomerPaymentEntity): Long

    @Query("SELECT * FROM customer_payments WHERE customer_id = :customerId ORDER BY paid_at DESC, id DESC")
    fun observeForCustomer(customerId: Long): Flow<List<CustomerPaymentEntity>>

    @Query("SELECT * FROM customer_payments WHERE id = :id")
    suspend fun getById(id: Long): CustomerPaymentEntity?
}
