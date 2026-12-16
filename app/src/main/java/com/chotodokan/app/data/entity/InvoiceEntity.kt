package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Stored as its name (TEXT) by Room's built-in enum support. */
enum class InvoiceStatus { ACTIVE, CANCELLED }

/**
 * A saved invoice. Never deleted and never edited after saving, except that an
 * [InvoiceStatus.ACTIVE] invoice can be cancelled once (A4). Customer name and phone
 * are copied in at the time of sale.
 */
@Entity(
    tableName = "invoices",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customer_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index("invoice_number", unique = true),
        Index("invoice_date"),
        Index("customer_id"),
        Index("status"),
    ],
)
data class InvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** `YYYY-NNNN`, ASCII digits. */
    @ColumnInfo(name = "invoice_number") val invoiceNumber: String,
    /** Null for a walk-in customer (সাধারণ ক্রেতা). */
    @ColumnInfo(name = "customer_id") val customerId: Long?,
    @ColumnInfo(name = "customer_name_snapshot") val customerNameSnapshot: String,
    @ColumnInfo(name = "customer_phone_snapshot") val customerPhoneSnapshot: String?,
    @ColumnInfo(name = "invoice_date") val invoiceDate: Long,
    @ColumnInfo(name = "subtotal_paisa") val subtotalPaisa: Long,
    @ColumnInfo(name = "discount_paisa") val discountPaisa: Long,
    @ColumnInfo(name = "total_paisa") val totalPaisa: Long,
    @ColumnInfo(name = "paid_paisa") val paidPaisa: Long,
    val status: InvoiceStatus = InvoiceStatus.ACTIVE,
    @ColumnInfo(name = "cancelled_at") val cancelledAt: Long? = null,
    @ColumnInfo(name = "cancel_reason") val cancelReason: String? = null,
    val note: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
