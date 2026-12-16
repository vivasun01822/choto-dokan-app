package com.chotodokan.app.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.inMemoryDatabase
import com.chotodokan.app.data.value
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ProductRepositoryTest {

    private val db = inMemoryDatabase()
    private var now = 1_000L
    private val repository = ProductRepository(db.productDao(), clock = { now })

    @After
    fun tearDown() = db.close()

    private fun failure(result: WriteResult<*>): WriteError {
        assertTrue("Expected failure, got $result", result is WriteResult.Failure)
        return (result as WriteResult.Failure).error
    }

    @Test
    fun add_savesTrimmedProduct() = runTest {
        val id = repository.add("  লাল বালতি ", 12_000, 9_000, " ডজন ", " a.jpg ").value()
        val saved = repository.getById(id)!!
        assertEquals("লাল বালতি", saved.name)
        assertEquals("ডজন", saved.unit)
        assertEquals("a.jpg", saved.imageFile)
        assertEquals(1_000, saved.createdAt)
        assertEquals(1_000, saved.updatedAt)
    }

    @Test
    fun add_zeroPrices_areAllowed() = runTest {
        repository.add("ফ্রি মগ", 0, 0).value()
    }

    @Test
    fun add_validation() = runTest {
        assertEquals(WriteError.Invalid(InvalidReason.NAME_EMPTY), failure(repository.add(" ", 100, 50)))
        assertEquals(WriteError.Invalid(InvalidReason.NAME_TOO_LONG), failure(repository.add("ক".repeat(101), 100, 50)))
        assertEquals(WriteError.Invalid(InvalidReason.NEGATIVE_PRICE), failure(repository.add("মগ", -1, 50)))
        assertEquals(WriteError.Invalid(InvalidReason.NEGATIVE_PRICE), failure(repository.add("মগ", 100, -1)))
        assertEquals(WriteError.Invalid(InvalidReason.UNIT_EMPTY), failure(repository.add("মগ", 100, 50, " ")))
        assertEquals(0, db.countRows("products"))
        repository.add("ক".repeat(100), 100, 50).value()
    }

    @Test
    fun update_changesDetailsAndKeepsCreatedAt() = runTest {
        val id = repository.add("মগ", 3_000, 2_000).value()
        now = 2_000
        repository.update(id, "বড় মগ", 3_500, 2_200, "সেট", null).value()
        val saved = repository.getById(id)!!
        assertEquals("বড় মগ", saved.name)
        assertEquals(3_500, saved.salePricePaisa)
        assertEquals(2_200, saved.costPricePaisa)
        assertEquals("সেট", saved.unit)
        assertNull(saved.imageFile)
        assertEquals(1_000, saved.createdAt)
        assertEquals(2_000, saved.updatedAt)
        assertEquals(WriteError.NotFound, failure(repository.update(999, "x", 1, 1, "পিস", null)))
    }

    @Test
    fun archiveAndRestore() = runTest {
        val id = repository.add("মগ", 3_000, 2_000).value()
        repository.setActive(id, false).value()
        assertTrue(repository.observeActive().first().isEmpty())
        assertEquals(listOf(id), repository.observeArchived().first().map { it.id })

        repository.setActive(id, true).value()
        assertEquals(listOf(id), repository.observeActive().first().map { it.id })
        assertEquals(WriteError.NotFound, failure(repository.setActive(999, false)))
    }

    @Test
    fun search_byNamePartAndWildcardsAsText() = runTest {
        repository.add("লাল বালতি", 1, 1).value()
        repository.add("নীল বালতি", 1, 1).value()
        repository.add("মগ_ছোট", 1, 1).value()

        assertEquals(2, repository.observeActive(" বালতি ").first().size)
        assertEquals(listOf("মগ_ছোট"), repository.observeActive("_").first().map { it.name })
        assertTrue(repository.observeActive("%").first().isEmpty())
        assertEquals(3, repository.observeActive().first().size)
    }
}
