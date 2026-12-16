package com.chotodokan.app.data.repository

import com.chotodokan.app.data.dao.ProductDao
import com.chotodokan.app.data.entity.ProductEntity
import kotlinx.coroutines.flow.Flow

/**
 * Products (docs/03-database-schema.md §3.2). Products are archived, never deleted, so
 * old invoices keep working. Photo files are handled by `ImageStore` (Milestone 3);
 * this class only stores the file name.
 */
class ProductRepository(
    private val dao: ProductDao,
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
     * copy of name, unit and prices.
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
