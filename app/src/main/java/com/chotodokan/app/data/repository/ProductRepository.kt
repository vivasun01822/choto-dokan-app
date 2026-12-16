package com.chotodokan.app.data.repository

import com.chotodokan.app.data.dao.ProductDao
import com.chotodokan.app.data.entity.ProductEntity
import com.chotodokan.app.data.local.ImageStore
import kotlinx.coroutines.flow.Flow

/**
 * Products (docs/03-database-schema.md §3.2). Products are archived, never deleted, so
 * old invoices keep working.
 *
 * Photos: the database stores only the file name; [ImageStore] saves the file before the
 * product is saved. When a saved [update] replaces or removes a photo, the old file is deleted
 * (ADR-08). A failed write deletes nothing, so the form can be saved again with the same photo.
 */
class ProductRepository(
    private val dao: ProductDao,
    private val imageStore: ImageStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Active products whose name contains [query] (blank = all), sorted by name. */
    fun observeActive(query: String = ""): Flow<List<ProductEntity>> = dao.observeActive(escapeLike(query.trim()))

    fun observeArchived(): Flow<List<ProductEntity>> = dao.observeArchived()

    suspend fun getById(id: Long): ProductEntity? = dao.getById(id)

    /** Saves a new product and returns its id. */
    suspend fun add(
        name: String,
        salePricePaisa: Long,
        costPricePaisa: Long,
        unit: String = ProductEntity.DEFAULT_UNIT,
        imageFile: String? = null,
    ): WriteResult<Long> = safeWrite {
        validate(name, salePricePaisa, costPricePaisa, unit)?.let { return invalid(it) }
        val now = clock()
        val id = dao.insert(
            ProductEntity(
                name = name.trim(),
                salePricePaisa = salePricePaisa,
                costPricePaisa = costPricePaisa,
                unit = unit.trim(),
                imageFile = imageFile.trimToNull(),
                createdAt = now,
                updatedAt = now,
            ),
        )
        WriteResult.Success(id)
    }

    /**
     * Changes a product's details. Existing invoices are not affected: they hold their own
     * copy of name, unit and prices. Pass the current [imageFile] to keep the photo, another
     * name to replace it, or null to remove it.
     */
    suspend fun update(
        id: Long,
        name: String,
        salePricePaisa: Long,
        costPricePaisa: Long,
        unit: String,
        imageFile: String?,
    ): WriteResult<Unit> = safeWrite {
        validate(name, salePricePaisa, costPricePaisa, unit)?.let { return invalid(it) }
        val existing = dao.getById(id) ?: return WriteResult.Failure(WriteError.NotFound)
        val changed = existing.copy(
            name = name.trim(),
            salePricePaisa = salePricePaisa,
            costPricePaisa = costPricePaisa,
            unit = unit.trim(),
            imageFile = imageFile.trimToNull(),
            updatedAt = clock(),
        )
        if (dao.update(changed) == 0) return WriteResult.Failure(WriteError.NotFound)
        // Only after the row is saved: the old photo is no longer used by any product.
        val oldImage = existing.imageFile
        if (oldImage != null && oldImage != changed.imageFile) imageStore.delete(oldImage)
        WriteResult.Success(Unit)
    }

    /** Archives ([active] = false) or restores a product. */
    suspend fun setActive(id: Long, active: Boolean): WriteResult<Unit> = safeWrite {
        if (dao.setActive(id, active, clock()) == 0) return WriteResult.Failure(WriteError.NotFound)
        WriteResult.Success(Unit)
    }

    private fun validate(name: String, sale: Long, cost: Long, unit: String): InvalidReason? = when {
        name.isBlank() -> InvalidReason.NAME_EMPTY
        name.trim().length > MAX_NAME_LENGTH -> InvalidReason.NAME_TOO_LONG
        sale < 0 || cost < 0 -> InvalidReason.NEGATIVE_PRICE
        unit.isBlank() -> InvalidReason.UNIT_EMPTY
        else -> null
    }
}
