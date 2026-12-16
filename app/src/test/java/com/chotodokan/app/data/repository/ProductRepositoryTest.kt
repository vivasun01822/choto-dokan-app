package com.chotodokan.app.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.inMemoryDatabase
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.value
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
class ProductRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = inMemoryDatabase()
    private var now = 1_000L
    private val images = ImageStore(context)
    private val repository = ProductRepository(db.productDao(), images, clock = { now })
    private val photoDir = File(context.filesDir, ImageStore.DIRECTORY)

    /** A photo file as ImageStore would have saved it. Its content does not matter here. */
    private fun photo(name: String): String {
        photoDir.mkdirs()
        File(photoDir, name).writeText("jpeg")
        return name
    }

    private fun photoExists(name: String) = File(photoDir, name).exists()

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

    // --- photos (Milestone 3, ADR-08) ---

    @Test
    fun update_replacingPhoto_deletesOldFileAfterSaving() = runTest {
        val old = photo("old-1.jpg")
        val new = photo("new-1.jpg")
        val id = repository.add("মগ", 3_000, 2_000, imageFile = old).value()

        repository.update(id, "মগ", 3_000, 2_000, "পিস", new).value()

        assertEquals(new, repository.getById(id)!!.imageFile)
        assertFalse(photoExists(old))
        assertTrue(photoExists(new))
    }

    @Test
    fun update_removingPhoto_deletesOldFile() = runTest {
        val old = photo("old-2.jpg")
        val id = repository.add("মগ", 3_000, 2_000, imageFile = old).value()

        repository.update(id, "মগ", 3_000, 2_000, "পিস", null).value()

        assertNull(repository.getById(id)!!.imageFile)
        assertFalse(photoExists(old))
    }

    @Test
    fun update_keepingPhoto_keepsFile() = runTest {
        val kept = photo("kept-1.jpg")
        val id = repository.add("মগ", 3_000, 2_000, imageFile = kept).value()

        repository.update(id, "বড় মগ", 3_500, 2_000, "পিস", kept).value()

        assertTrue(photoExists(kept))
    }

    @Test
    fun failedWrites_deleteNoPhoto() = runTest {
        val old = photo("old-3.jpg")
        val new = photo("new-3.jpg")
        val id = repository.add("মগ", 3_000, 2_000, imageFile = old).value()

        // Invalid input: nothing saved, both files stay (the form can be saved again).
        assertEquals(WriteError.Invalid(InvalidReason.NAME_EMPTY), failure(repository.update(id, " ", 1, 1, "পিস", new)))
        assertEquals(WriteError.NotFound, failure(repository.update(999, "মগ", 1, 1, "পিস", new)))
        // A failed add keeps the photo too.
        assertEquals(WriteError.Invalid(InvalidReason.NEGATIVE_PRICE), failure(repository.add("মগ", -1, 1, imageFile = new)))

        assertEquals(old, repository.getById(id)!!.imageFile)
        assertTrue(photoExists(old))
        assertTrue(photoExists(new))
    }

    @Test
    fun archiveAndRestore_keepPhoto() = runTest {
        val kept = photo("kept-2.jpg")
        val id = repository.add("মগ", 3_000, 2_000, imageFile = kept).value()

        repository.setActive(id, false).value()
        repository.setActive(id, true).value()

        assertEquals(kept, repository.getById(id)!!.imageFile)
        assertTrue(photoExists(kept))
    }

    @Test
    fun update_missingOldPhotoFile_stillSaves() = runTest {
        val id = repository.add("মগ", 3_000, 2_000, imageFile = "gone-1.jpg").value()
        val new = photo("new-4.jpg")

        repository.update(id, "মগ", 3_000, 2_000, "পিস", new).value()

        assertEquals(new, repository.getById(id)!!.imageFile)
    }
}
