package com.chotodokan.app.domain.image

/** Width and height in pixels. */
data class PixelSize(val width: Int, val height: Int) {
    val longEdge: Int get() = maxOf(width, height)
}

/**
 * How to turn a photo upright, read from its EXIF orientation tag (risk R6).
 * Rotate clockwise by [rotationDegrees] first, then mirror left-to-right when [mirror] is set
 * (the same order as `Matrix.setRotate(...)` followed by `postScale(-1, 1)`).
 */
data class OrientationFix(val rotationDegrees: Int, val mirror: Boolean) {
    /** True when width and height swap (90 or 270 degrees). */
    val swapsSides: Boolean get() = rotationDegrees % 180 != 0

    companion object {
        val NONE = OrientationFix(0, false)
    }
}

/**
 * Pure sizing rules used by `ImageStore` (ADR-08, risk R4). Plain Kotlin, no Android imports.
 */
object ImageSizing {

    /** Longest edge of a saved product photo (ADR-08). */
    const val MAX_SAVED_EDGE = 1024

    /** JPEG quality of a saved product photo (ADR-08). */
    const val JPEG_QUALITY = 80

    /**
     * The largest power-of-two `inSampleSize` for `BitmapFactory` that still decodes the image
     * with its long edge at least [targetEdge]. So a 12 MP photo is never fully decoded into
     * memory, yet the final scale step always shrinks (never enlarges) the picture.
     */
    fun sampleSize(source: PixelSize, targetEdge: Int): Int {
        require(targetEdge > 0) { "targetEdge must be positive" }
        if (source.width <= 0 || source.height <= 0) return 1
        var sample = 1
        while (source.longEdge / (sample * 2) >= targetEdge) sample *= 2
        return sample
    }

    /**
     * Size after shrinking [source] so its long edge is at most [maxEdge], keeping the
     * aspect ratio. Small images are kept as they are (never enlarged). Each side is at least 1.
     */
    fun scaledSize(source: PixelSize, maxEdge: Int): PixelSize {
        require(maxEdge > 0) { "maxEdge must be positive" }
        if (source.width <= 0 || source.height <= 0) return PixelSize(1, 1)
        if (source.longEdge <= maxEdge) return source
        // Integer maths, rounded to nearest, so 4000x3000 -> 1024x768 exactly.
        return if (source.width >= source.height) {
            PixelSize(maxEdge, roundedRatio(source.height, maxEdge, source.width))
        } else {
            PixelSize(roundedRatio(source.width, maxEdge, source.height), maxEdge)
        }
    }

    /** Size after applying [fix]: width and height swap for quarter turns. */
    fun orientedSize(size: PixelSize, fix: OrientationFix): PixelSize =
        if (fix.swapsSides) PixelSize(size.height, size.width) else size

    /**
     * Maps an EXIF orientation value (1-8, as in `ExifInterface.ORIENTATION_*`) to a fix.
     * Unknown or missing values mean "already upright".
     */
    fun orientationFix(exifOrientation: Int): OrientationFix = when (exifOrientation) {
        2 -> OrientationFix(0, mirror = true) // FLIP_HORIZONTAL
        3 -> OrientationFix(180, mirror = false) // ROTATE_180
        4 -> OrientationFix(180, mirror = true) // FLIP_VERTICAL
        5 -> OrientationFix(90, mirror = true) // TRANSPOSE
        6 -> OrientationFix(90, mirror = false) // ROTATE_90
        7 -> OrientationFix(270, mirror = true) // TRANSVERSE
        8 -> OrientationFix(270, mirror = false) // ROTATE_270
        else -> OrientationFix.NONE // 0 UNDEFINED, 1 NORMAL, anything else
    }

    private fun roundedRatio(value: Int, numerator: Int, denominator: Int): Int {
        val result = (value.toLong() * numerator + denominator / 2) / denominator
        return result.toInt().coerceAtLeast(1)
    }
}
