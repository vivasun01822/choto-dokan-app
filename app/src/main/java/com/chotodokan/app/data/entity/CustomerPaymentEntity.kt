package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Money a customer paid towards their due (টাকা জমা). Never deleted. */
@Entity(
    tableName = "customer_payments",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = InvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoice_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("customer_id"), Index("invoice_id"), Index("paid_at")],
)
data class CustomerPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "customer_id") val customerId: Long,
    /** Optional: the invoice this payment is for. */
    @ColumnInfo(name = "invoice_id") val invoiceId: Long? = null,
    @ColumnInfo(name = "amount_paisa") val amountPaisa: Long,
    @ColumnInfo(name = "paid_at") val paidAt: Long,
    val note: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
