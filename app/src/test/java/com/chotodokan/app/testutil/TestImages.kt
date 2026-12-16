package com.chotodokan.app.testutil

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.UUID

/** Test pictures. Needs Robolectric's native graphics so JPEG files are real. */
object TestImages {

    /**
     * Writes a JPEG of [width] x [height]: left half red, right half blue, so tests can tell
     * which way it was turned. [exifOrientation] is stored in the EXIF block when given.
     */
    fun jpeg(context: Context, width: Int, height: Int, exifOrientation: Int? = null, into: File? = null): Uri {
        val file = into ?: File(File(context.cacheDir, "test-src").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        paint.color = Color.RED
        canvas.drawRect(0f, 0f, width / 2f, height.toFloat(), paint)
        paint.color = Color.BLUE
        canvas.drawRect(width / 2f, 0f, width.toFloat(), height.toFloat(), paint)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        if (exifOrientation != null) {
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation.toString())
                saveAttributes()
            }
        }
        return Uri.fromFile(file)
    }

    /** A file that is not a picture. */
    fun notAnImage(context: Context): Uri {
        val file = File(File(context.cacheDir, "test-src").apply { mkdirs() }, "${UUID.randomUUID()}.jpg")
        file.writeText("not a picture")
        return Uri.fromFile(file)
    }

    /** True when the colour is mostly red (JPEG changes exact values). */
    fun isReddish(color: Int) = Color.red(color) > 150 && Color.blue(color) < 100

    fun isBluish(color: Int) = Color.blue(color) > 150 && Color.red(color) < 100
}
