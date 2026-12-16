package com.chotodokan.app.data.local

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.testutil.TestImages
import com.chotodokan.app.testutil.resetFileProviderCache
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = ImageStore(context)
    private val photoDir = File(context.filesDir, ImageStore.DIRECTORY)

    @Before
    fun setUp() = resetFileProviderCache()

    private suspend fun import(uri: Uri): String {
        val result = store.importPhoto(uri)
        assertTrue("Expected saved, got $result", result is ImageImportResult.Saved)
        return (result as ImageImportResult.Saved).fileName
    }

    private fun savedSize(fileName: String): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(File(photoDir, fileName).path, options)
        return options.outWidth to options.outHeight
    }

    @Test
    fun import_largePhoto_isShrunkTo1024AndSavedAsJpegFile() = runTest {
        val name = import(TestImages.jpeg(context, 3000, 2000))

        assertTrue(name.matches(Regex("[0-9a-f-]+\\.jpg")))
        assertTrue(File(photoDir, name).isFile)
        assertEquals(1024 to 683, savedSize(name))
        // Only the finished file is left: no temporary files.
        assertEquals(listOf(name), photoDir.list()!!.toList())
    }

    @Test
    fun import_portraitPhoto_keepsAspectRatio() = runTest {
        val name = import(TestImages.jpeg(context, 1500, 4000))
        assertEquals(384 to 1024, savedSize(name))
    }

    @Test
    fun import_smallPhoto_isNotEnlarged() = runTest {
        val name = import(TestImages.jpeg(context, 300, 200))
        assertEquals(300 to 200, savedSize(name))
    }

    @Test
    fun import_exifRotate90_isTurnedUpright() = runTest {
        // Landscape pixels, camera says "turn 90° clockwise": the red left half ends up on top.
        val name = import(TestImages.jpeg(context, 1200, 800, ExifInterface.ORIENTATION_ROTATE_90))

        assertEquals(683 to 1024, savedSize(name))
        val bitmap = BitmapFactory.decodeFile(File(photoDir, name).path)
        assertTrue(TestImages.isReddish(bitmap.getPixel(bitmap.width / 2, 20)))
        assertTrue(TestImages.isBluish(bitmap.getPixel(bitmap.width / 2, bitmap.height - 20)))
        // The saved file carries no rotation, so viewers do not turn it a second time.
        val exif = ExifInterface(File(photoDir, name).path)
        assertTrue(
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) in
                setOf(ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_UNDEFINED),
        )
    }

    @Test
    fun import_exifRotate270_redEndsAtBottom() = runTest {
        val name = import(TestImages.jpeg(context, 1200, 800, ExifInterface.ORIENTATION_ROTATE_270))
        val bitmap = BitmapFactory.decodeFile(File(photoDir, name).path)
        assertEquals(683, bitmap.width)
        assertTrue(TestImages.isBluish(bitmap.getPixel(bitmap.width / 2, 20)))
        assertTrue(TestImages.isReddish(bitmap.getPixel(bitmap.width / 2, bitmap.height - 20)))
    }

    @Test
    fun import_notAPicture_failsAndLeavesNoFile() = runTest {
        assertEquals(ImageImportResult.Failed(ImageImportError.UNREADABLE), store.importPhoto(TestImages.notAnImage(context)))
        assertTrue(photoDir.list().orEmpty().isEmpty())
    }

    @Test
    fun import_emptyCameraFile_failsUnreadable() = runTest {
        val empty = File(context.cacheDir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
        assertEquals(ImageImportResult.Failed(ImageImportError.UNREADABLE), store.importPhoto(Uri.fromFile(empty)))
    }

    @Test
    fun import_missingSource_failsWithoutCrash() = runTest {
        val result = store.importPhoto(Uri.fromFile(File(context.cacheDir, "nope.jpg")))
        assertTrue(result is ImageImportResult.Failed)
    }

    @Test
    fun loadPreview_shrinksNearRequestedSize() = runTest {
        val name = import(TestImages.jpeg(context, 3000, 2000))
        val preview = store.loadPreview(name, 256)!!
        assertTrue(preview.width in 256 until 512)
    }

    @Test
    fun loadPreview_missingOrDeletedFile_returnsNull() = runTest {
        assertNull(store.loadPreview(null, 256))
        assertNull(store.loadPreview("0f1e2d3c-0000-0000-0000-000000000000.jpg", 256))

        val name = import(TestImages.jpeg(context, 400, 300))
        assertNotNull(store.loadPreview(name, 256)) // now cached
        // Deleted by hand (file manager), not through the store: the cached preview is not
        // used once the file is gone, so the placeholder shows.
        assertTrue(File(photoDir, name).delete())
        assertFalse(store.exists(name))
        assertNull(store.loadPreview(name, 256))
        assertTrue(store.delete(name))
    }

    @Test
    fun loadPreview_corruptFile_returnsNull() = runTest {
        photoDir.mkdirs()
        File(photoDir, "abc.jpg").writeText("broken")
        assertNull(store.loadPreview("abc.jpg", 256))
    }

    @Test
    fun delete_removesFileAndIsSafeToRepeat() = runTest {
        val name = import(TestImages.jpeg(context, 400, 300))
        assertTrue(store.delete(name))
        assertFalse(File(photoDir, name).exists())
        assertTrue(store.delete(name))
        assertTrue(store.delete(null))
    }

    @Test
    fun fileFor_refusesNamesThatAreNotPhotos() {
        assertNull(store.fileFor(null))
        assertNull(store.fileFor("../choto_dokan.db"))
        assertNull(store.fileFor("a/b.jpg"))
        assertNull(store.fileFor("photo.png"))
        assertNull(store.fileFor(""))
        assertEquals(File(photoDir, "a-1.jpg"), store.fileFor("a-1.jpg"))
        // A refused name is never deleted.
        File(context.filesDir, "keep.jpg").writeText("x")
        runTest { assertFalse(store.delete("../keep.jpg")) }
        assertTrue(File(context.filesDir, "keep.jpg").exists())
    }

    @Test
    fun captureUri_isFileProviderUri_andImportsAndClears() = runTest {
        val uri = store.newCaptureUri()
        assertEquals("content", uri.scheme)
        assertEquals(ImageStore.authority(context), uri.authority)

        val captureDir = File(context.cacheDir, ImageStore.CAPTURE_DIRECTORY)
        val captureFile = captureDir.listFiles()!!.single()
        // The camera app writes the photo into the file behind the URI.
        TestImages.jpeg(context, 2000, 1500, into = captureFile)

        val name = import(uri)
        assertEquals(1024 to 768, savedSize(name))

        store.clearCaptures()
        assertTrue(captureDir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun newCaptureUri_removesEarlierCaptures() = runTest {
        store.newCaptureUri()
        store.newCaptureUri()
        assertEquals(1, File(context.cacheDir, ImageStore.CAPTURE_DIRECTORY).listFiles()!!.size)
    }
}
