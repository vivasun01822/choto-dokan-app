package com.chotodokan.app.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.chotodokan.app.data.entity.CalculationEntity
import kotlinx.coroutines.flow.Flow

/** Calculator history. `calculations` is the only table the user may clear. */
@Dao
interface CalculationDao {

    @Insert
    suspend fun insert(calculation: CalculationEntity): Long

    @Query("SELECT * FROM calculations ORDER BY created_at DESC, id DESC")
    fun observeAll(): Flow<List<CalculationEntity>>

    /** Returns the number of rows removed. */
    @Query("DELETE FROM calculations")
    suspend fun clearAll(): Int
}
