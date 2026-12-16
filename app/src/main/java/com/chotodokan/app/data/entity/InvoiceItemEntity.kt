package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One line of an invoice. Name, unit, sale price and cost price are snapshots taken when
 * the invoice was saved; reports and PDFs read only these columns.
 * [productId] is an informational link with no foreign key, so later product changes
 * never affect history.
 */
@Entity(
    tableName = "invoice_items",
    foreignKeys = [
        ForeignKey(
            entity = InvoiceEntity::class,
            parentColumns = ["id"],
            childColumns = ["invoice_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("invoice_id"), Index("product_id")],
)
data class InvoiceItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "invoice_id") val invoiceId: Long,
    @ColumnInfo(name = "product_id") val productId: Long?,
    @ColumnInfo(name = "product_name_snapshot") val productNameSnapshot: String,
    @ColumnInfo(name = "unit_snapshot") val unitSnapshot: String,
    val quantity: Int,
    @ColumnInfo(name = "unit_price_paisa") val unitPricePaisa: Long,
    @ColumnInfo(name = "unit_cost_paisa") val unitCostPaisa: Long,
    @ColumnInfo(name = "line_total_paisa") val lineTotalPaisa: Long,
)
