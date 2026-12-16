package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.chotodokan.app.data.entity.ProductEntity
import kotlinx.coroutines.flow.Flow

/** Products are never deleted (rule 3): this DAO has no delete method. */
@Dao
interface ProductDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(product: ProductEntity): Long

    /** Returns the number of rows changed (0 when the id does not exist). */
    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(product: ProductEntity): Int

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): ProductEntity?

    /** Active products whose name contains [escapedQuery] (already LIKE-escaped). */
    @Query(
        """
        SELECT * FROM products
        WHERE is_active = 1 AND name LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        ORDER BY name COLLATE NOCASE, id
        """,
    )
    fun observeActive(escapedQuery: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE is_active = 0 ORDER BY name COLLATE NOCASE, id")
    fun observeArchived(): Flow<List<ProductEntity>>

    @Query("UPDATE products SET is_active = :active, updated_at = :updatedAt WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean, updatedAt: Long): Int

    @Query("SELECT COUNT(*) FROM products")
    suspend fun count(): Int
}
