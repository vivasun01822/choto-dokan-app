package com.chotodokan.app.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A product the shop sells. Never deleted once created; archived with [isActive] = false.
 * Invoices keep their own copy of name, unit and prices, so editing a product never
 * changes an old invoice.
 */
@Entity(
    tableName = "products",
    indices = [Index("name"), Index("is_active")],
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "sale_price_paisa") val salePricePaisa: Long,
    @ColumnInfo(name = "cost_price_paisa") val costPricePaisa: Long,
    val unit: String = DEFAULT_UNIT,
    /** File name inside `filesDir/product_images/` (ADR-08), or null without a photo. */
    @ColumnInfo(name = "image_file") val imageFile: String? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    companion object {
        const val DEFAULT_UNIT = "পিস"
    }
}
