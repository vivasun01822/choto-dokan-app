package com.chotodokan.app.data.local

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.chotodokan.app.domain.image.ImageSizing
import com.chotodokan.app.domain.image.OrientationFix
import com.chotodokan.app.domain.image.PixelSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/** Why a photo could not be saved. Each maps to one Bengali message in the ViewModel. */
enum class ImageImportError {
    /** The picture could not be opened or decoded (not an image, permission gone, empty camera file). */
    UNREADABLE,

    /** The phone has no free storage. */
    STORAGE_FULL,

    /** The picture is too large to process on this phone. */
    TOO_LARGE,

    /** Writing the file failed for another reason. */
    WRITE_FAILED,
}

sealed interface ImageImportResult {
    /** Saved as [fileName] inside `filesDir/product_images/`. */
    data class Saved(val fileName: String) : ImageImportResult
    data class Failed(val error: ImageImportError) : ImageImportResult
}

/**
 * Product photos on disk (ADR-08, ADR-09, risks R4-R6).
 *
 * - Photos live in `filesDir/product_images/<uuid>.jpg`. The database stores only the file name.
 * - [importPhoto] reads a camera or gallery picture, applies its EXIF orientation, shrinks it to
 *   at most 1024 px on the long edge and saves it as JPEG quality 80. The original is never
 *   decoded at full size.
 * - A missing or unreadable file is never an error for callers: [loadPreview] returns null and
 *   the screen shows a placeholder.
 * - Camera pictures are first written to `cacheDir/camera/` through `FileProvider`
 *   ([newCaptureUri]) and removed with [clearCaptures] once imported.
 *
 * File names are random, so a name is never reused and cached previews never go stale.
 */
class ImageStore(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val appContext = context.applicationContext
    private val directory = File(appContext.filesDir, DIRECTORY)
    private val captureDirectory = File(appContext.cacheDir, CAPTURE_DIRECTORY)
    private val cleanupScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    /** Recently shown previews, keyed by file name and size. About 1/16 of the app's memory. */
    private val previews = object : LruCache<String, Bitmap>(previewCacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** The photo file for [fileName], or null when the name is not one this store creates. */
    fun fileFor(fileName: String?): File? =
        fileName?.takeIf { FILE_NAME.matches(it) }?.let { File(directory, it) }

    /** True when the photo file exists. */
    suspend fun exists(fileName: String?): Boolean = withContext(ioDispatcher) {
        fileFor(fileName)?.isFile == true
    }

    /**
     * Creates an empty file for the camera app to write into and returns its `content://` URI.
     * Any earlier capture file is removed first: only one photo is taken at a time.
     */
    suspend fun newCaptureUri(): Uri = withContext(ioDispatcher) {
        clearCapturesNow()
        if (!captureDirectory.isDirectory && !captureDirectory.mkdirs()) {
            throw IOException("Cannot create ${captureDirectory.name}")
        }
        val file = File(captureDirectory, "capture-${UUID.randomUUID()}.jpg")
        if (!file.createNewFile()) throw IOException("Cannot create capture file")
        FileProvider.getUriForFile(appContext, authority(appContext), file)
    }

    /** Removes camera files from [newCaptureUri]. */
    suspend fun clearCaptures() = withContext(ioDispatcher) { clearCapturesNow() }

    /**
     * Reads the picture at [source] (camera `FileProvider` URI, gallery URI or file URI), turns it
     * upright, shrinks it and saves it. Returns the new file name, or why it failed.
     */
    suspend fun importPhoto(source: Uri): ImageImportResult = withContext(ioDispatcher) {
        try {
            importOrThrow(source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (tooBig: OutOfMemoryError) {
            ImageImportResult.Failed(ImageImportError.TOO_LARGE)
        } catch (denied: SecurityException) {
            ImageImportResult.Failed(ImageImportError.UNREADABLE)
        } catch (io: IOException) {
            ImageImportResult.Failed(if (isNoSpace(io)) ImageImportError.STORAGE_FULL else ImageImportError.WRITE_FAILED)
        }
    }

    /**
     * Decodes [fileName] with its long edge close to [maxEdgePx] (never more than twice that).
     * Returns null when there is no photo, the file is missing (for example deleted by hand) or
     * it cannot be read, so the caller shows the placeholder. A cached preview is used only
     * while its file still exists.
     */
    suspend fun loadPreview(fileName: String?, maxEdgePx: Int): Bitmap? {
        val file = fileFor(fileName) ?: return null
        val key = "${file.name}@$maxEdgePx"
        return withContext(ioDispatcher) {
            if (!file.isFile) {
                removePreviews(file.name)
                return@withContext null
            }
            previews.get(key) ?: try {
                decodeFile(file, maxEdgePx)?.also { previews.put(key, it) }
            } catch (tooBig: OutOfMemoryError) {
                null
            }
        }
    }

    /** Deletes a photo file. Returns true when no such file remains. Never throws. */
    suspend fun delete(fileName: String?): Boolean = withContext(ioDispatcher) { deleteNow(fileName) }

    /**
     * Deletes a photo file in the background, for callers that are going away (a closed form
     * dropping a photo that was never saved).
     */
    fun discard(fileName: String?) {
        if (fileName == null) return
        cleanupScope.launch { deleteNow(fileName) }
    }

    // --- internals ---

    private fun importOrThrow(source: Uri): ImageImportResult {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(source).use { BitmapFactory.decodeStream(it, null, bounds) }
        val sourceSize = PixelSize(bounds.outWidth, bounds.outHeight)
        if (sourceSize.width <= 0 || sourceSize.height <= 0) return failed(ImageImportError.UNREADABLE)

        val fix = readOrientation(source)
        val options = BitmapFactory.Options().apply {
            inSampleSize = ImageSizing.sampleSize(sourceSize, ImageSizing.MAX_SAVED_EDGE)
        }
        val decoded = open(source).use { BitmapFactory.decodeStream(it, null, options) }
            ?: return failed(ImageImportError.UNREADABLE)

        // transform() returns the same object when nothing needs to change.
        val upright = transform(decoded, fix)
        try {
            return write(upright)
        } finally {
            if (upright !== decoded) upright.recycle()
            decoded.recycle()
        }
    }

    private fun transform(decoded: Bitmap, fix: OrientationFix): Bitmap {
        val decodedSize = PixelSize(decoded.width, decoded.height)
        val target = ImageSizing.scaledSize(decodedSize, ImageSizing.MAX_SAVED_EDGE)
        if (target == decodedSize && fix == OrientationFix.NONE) return decoded
        val matrix = Matrix().apply {
            setScale(target.width.toFloat() / decodedSize.width, target.height.toFloat() / decodedSize.height)
            postRotate(fix.rotationDegrees.toFloat())
            if (fix.mirror) postScale(-1f, 1f)
        }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    private fun write(bitmap: Bitmap): ImageImportResult {
        if (!directory.isDirectory && !directory.mkdirs()) return failed(ImageImportError.WRITE_FAILED)
        val fileName = "${UUID.randomUUID()}.jpg"
        val target = File(directory, fileName)
        val temp = File(directory, "$fileName.tmp")
        try {
            val written = FileOutputStream(temp).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, ImageSizing.JPEG_QUALITY, out)
                out.flush()
                out.fd.sync()
                ok
            }
            if (!written || !temp.renameTo(target)) {
                temp.delete()
                return failed(if (isLowOnSpace()) ImageImportError.STORAGE_FULL else ImageImportError.WRITE_FAILED)
            }
        } catch (io: IOException) {
            temp.delete()
            throw io
        }
        return ImageImportResult.Saved(fileName)
    }

    private fun readOrientation(source: Uri): OrientationFix = try {
        val orientation = open(source).use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        ImageSizing.orientationFix(orientation)
    } catch (e: IOException) {
        OrientationFix.NONE
    } catch (e: RuntimeException) {
        // Some files carry broken EXIF blocks; the photo is still usable as it is.
        OrientationFix.NONE
    }

    private fun decodeFile(file: File, maxEdgePx: Int): Bitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val size = PixelSize(bounds.outWidth, bounds.outHeight)
        if (size.width <= 0 || size.height <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = ImageSizing.sampleSize(size, maxEdgePx) }
        return BitmapFactory.decodeFile(file.path, options)
    }

    private fun open(source: Uri): InputStream =
        appContext.contentResolver.openInputStream(source) ?: throw IOException("Cannot open $source")

    private fun deleteNow(fileName: String?): Boolean {
        val file = fileFor(fileName) ?: return fileName == null
        removePreviews(file.name)
        return try {
            !file.exists() || file.delete()
        } catch (denied: SecurityException) {
            false
        }
    }

    private fun removePreviews(fileName: String) {
        for (key in previews.snapshot().keys) {
            if (key.startsWith("$fileName@")) previews.remove(key)
        }
    }

    private fun clearCapturesNow() {
        captureDirectory.listFiles()?.forEach { it.delete() }
    }

    private fun isNoSpace(error: IOException): Boolean =
        error.message.orEmpty().let { "ENOSPC" in it || "No space" in it } || isLowOnSpace()

    /**
     * Only explains a write that already failed (to show "ফোনে জায়গা নেই"); nothing is reserved
     * in advance, so lint's advice to use StorageManager.allocateBytes does not apply.
     */
    @SuppressLint("UsableSpace")
    private fun isLowOnSpace(): Boolean = directory.usableSpace < MIN_FREE_BYTES

    private fun failed(error: ImageImportError) = ImageImportResult.Failed(error)

    companion object {
        const val DIRECTORY = "product_images"
        const val CAPTURE_DIRECTORY = "camera"

        /** Below this much free space a failed write is reported as "phone storage full". */
        private const val MIN_FREE_BYTES = 1L * 1024 * 1024

        /** Names created by [importPhoto]: a UUID and ".jpg". Anything else (paths, "..") is refused. */
        private val FILE_NAME = Regex("^[A-Za-z0-9-]{1,64}\\.jpg$")

        /** `FileProvider` authority declared in the manifest. */
        fun authority(context: Context): String = "${context.packageName}.fileprovider"

        private fun previewCacheBytes(): Int =
            (Runtime.getRuntime().maxMemory() / 16).coerceIn(1L * 1024 * 1024, 32L * 1024 * 1024).toInt()
    }
}
