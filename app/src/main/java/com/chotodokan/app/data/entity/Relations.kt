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
 * A customer with their current due: Σ(total − paid) over their ACTIVE invoices minus
 * Σ payments (docs/03-database-schema.md §3.3 rule 5).
 */
data class CustomerWithDue(
    @Embedded val customer: CustomerEntity,
    @ColumnInfo(name = "due_paisa") val duePaisa: Long,
)
