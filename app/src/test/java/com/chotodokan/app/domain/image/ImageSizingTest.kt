package com.chotodokan.app.domain.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSizingTest {

    @Test
    fun sampleSize_isLargestPowerOfTwoKeepingTarget() {
        assertEquals(1, ImageSizing.sampleSize(PixelSize(1024, 768), 1024))
        assertEquals(1, ImageSizing.sampleSize(PixelSize(2047, 1000), 1024))
        assertEquals(2, ImageSizing.sampleSize(PixelSize(2048, 1536), 1024))
        assertEquals(2, ImageSizing.sampleSize(PixelSize(4000, 3000), 1024)) // 12 MP: 2000x1500
        assertEquals(4, ImageSizing.sampleSize(PixelSize(3000, 4096), 1024)) // portrait
        assertEquals(8, ImageSizing.sampleSize(PixelSize(9000, 6000), 1024))
        assertEquals(1, ImageSizing.sampleSize(PixelSize(300, 200), 1024)) // small: never below 1
        assertEquals(16, ImageSizing.sampleSize(PixelSize(4000, 3000), 200)) // list thumbnail
    }

    @Test
    fun sampleSize_decodedImageIsNeverSmallerThanTarget() {
        for (edge in listOf(1024, 1500, 2047, 2048, 3000, 4032, 8000, 12000)) {
            val sample = ImageSizing.sampleSize(PixelSize(edge, edge / 2), 1024)
            assertTrue("edge $edge sample $sample", edge / sample >= 1024)
            assertTrue("edge $edge sample $sample", edge / (sample * 2) < 1024)
        }
    }

    @Test
    fun sampleSize_invalidSource_isOne() {
        assertEquals(1, ImageSizing.sampleSize(PixelSize(0, 0), 1024))
        assertEquals(1, ImageSizing.sampleSize(PixelSize(-1, 500), 1024))
    }

    @Test
    fun scaledSize_keepsAspectRatioWithinMaxEdge() {
        assertEquals(PixelSize(1024, 768), ImageSizing.scaledSize(PixelSize(4000, 3000), 1024))
        assertEquals(PixelSize(768, 1024), ImageSizing.scaledSize(PixelSize(3000, 4000), 1024))
        assertEquals(PixelSize(1024, 1024), ImageSizing.scaledSize(PixelSize(2000, 2000), 1024))
        assertEquals(PixelSize(1024, 576), ImageSizing.scaledSize(PixelSize(1920, 1080), 1024))
        assertEquals(PixelSize(1024, 683), ImageSizing.scaledSize(PixelSize(3000, 2001), 1024)) // 683.01 rounds down
        assertEquals(PixelSize(1024, 682), ImageSizing.scaledSize(PixelSize(2000, 1333), 1024))
    }

    @Test
    fun scaledSize_neverEnlargesAndNeverReachesZero() {
        assertEquals(PixelSize(640, 480), ImageSizing.scaledSize(PixelSize(640, 480), 1024))
        assertEquals(PixelSize(1024, 1), ImageSizing.scaledSize(PixelSize(10_000, 1), 1024))
        assertEquals(PixelSize(1, 1), ImageSizing.scaledSize(PixelSize(0, 10), 1024))
    }

    @Test
    fun orientationFix_coversAllExifValues() {
        assertEquals(OrientationFix.NONE, ImageSizing.orientationFix(0))
        assertEquals(OrientationFix.NONE, ImageSizing.orientationFix(1))
        assertEquals(OrientationFix(0, true), ImageSizing.orientationFix(2))
        assertEquals(OrientationFix(180, false), ImageSizing.orientationFix(3))
        assertEquals(OrientationFix(180, true), ImageSizing.orientationFix(4))
        assertEquals(OrientationFix(90, true), ImageSizing.orientationFix(5))
        assertEquals(OrientationFix(90, false), ImageSizing.orientationFix(6))
        assertEquals(OrientationFix(270, true), ImageSizing.orientationFix(7))
        assertEquals(OrientationFix(270, false), ImageSizing.orientationFix(8))
        assertEquals(OrientationFix.NONE, ImageSizing.orientationFix(99))
    }

    @Test
    fun orientedSize_swapsOnlyForQuarterTurns() {
        val size = PixelSize(1024, 768)
        assertEquals(PixelSize(768, 1024), ImageSizing.orientedSize(size, ImageSizing.orientationFix(6)))
        assertEquals(PixelSize(768, 1024), ImageSizing.orientedSize(size, ImageSizing.orientationFix(7)))
        assertEquals(size, ImageSizing.orientedSize(size, ImageSizing.orientationFix(3)))
        assertEquals(size, ImageSizing.orientedSize(size, ImageSizing.orientationFix(2)))
        assertFalse(OrientationFix.NONE.swapsSides)
    }
}
