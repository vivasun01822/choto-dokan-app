package com.chotodokan.app.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.inMemoryDatabase
import com.chotodokan.app.data.value
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalculationRepositoryTest {

    private val db = inMemoryDatabase()
    private var now = 1_000L
    private val repository = CalculationRepository(db.calculationDao(), clock = { now })

    @After
    fun tearDown() = db.close()

    @Test
    fun add_listNewestFirst_thenClear() = runTest {
        repository.add("12 × 35", "420").value()
        now = 2_000
        repository.add("100 ÷ 4", "25").value()

        val history = repository.observeAll().first()
        assertEquals(listOf("100 ÷ 4", "12 × 35"), history.map { it.expression })
        assertEquals(listOf(2_000L, 1_000L), history.map { it.createdAt })

        assertEquals(2, repository.clearAll().value())
        assertTrue(repository.observeAll().first().isEmpty())
    }
}
