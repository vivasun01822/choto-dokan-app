package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Relation

/** An invoice with its lines, read in one transaction. */
data class InvoiceWithItems(
    @Embedded val invoice: InvoiceEntity,
    @Relation(parentColumn = "id", entityColumn = "invoice_id")
    val items: List<InvoiceItemEntity>,
)

/**
 * A payment with whether it still counts. [isVoided] is true when the payment was made towards
 * an invoice that was later cancelled (A9): the payment row stays, but it no longer reduces the
 * customer's due, and the owner returns the money in person.
 */
data class PaymentWithStatus(
    @Embedded val payment: CustomerPaymentEntity,
    @ColumnInfo(name = "is_voided") val isVoided: Boolean,
)

/**
 * A customer with their current due: Σ(total − paid) over their ACTIVE invoices minus
 * Σ payments that still count (docs/03-database-schema.md §3.3 rule 5).
 */
data class CustomerWithDue(
    @Embedded val customer: CustomerEntity,
    @ColumnInfo(name = "due_paisa") val duePaisa: Long,
)
