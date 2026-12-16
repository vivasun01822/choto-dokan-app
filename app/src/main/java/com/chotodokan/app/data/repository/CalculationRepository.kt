package com.chotodokan.app.data.repository

import com.chotodokan.app.data.dao.CalculationDao
import com.chotodokan.app.data.entity.CalculationEntity
import kotlinx.coroutines.flow.Flow

/** Calculator history (হিসাব). The only data the user may clear. */
class CalculationRepository(
    private val dao: CalculationDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    fun observeAll(): Flow<List<CalculationEntity>> = dao.observeAll()

    suspend fun add(expression: String, resultText: String): WriteResult<Long> = safeWrite {
        val id = dao.insert(CalculationEntity(expression = expression, resultText = resultText, createdAt = clock()))
        WriteResult.Success(id)
    }

    /** Clears the whole history and returns how many entries were removed. */
    suspend fun clearAll(): WriteResult<Int> = safeWrite { WriteResult.Success(dao.clearAll()) }
}
