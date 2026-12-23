package com.restorationai.android.sync.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageSizingTest {

    @Test
    fun shrinksLongEdgeTo2048KeepingAspect() {
        assertEquals(2048 to 1536, ImageSizing.targetSize(4032, 3024))
        assertEquals(1536 to 2048, ImageSizing.targetSize(3024, 4032))
    }

    @Test
    fun neverUpscales() {
        assertEquals(1200 to 900, ImageSizing.targetSize(1200, 900))
    }

    @Test
    fun sampleSizeKeepsEnoughPixels() {
        assertEquals(1, ImageSizing.inSampleSize(4032, 3024)) // 4032/2 = 2016 < 2048
        assertEquals(4, ImageSizing.inSampleSize(8192, 6144)) // 8192/4 = 2048
        assertEquals(1, ImageSizing.inSampleSize(1000, 800))
    }

    @Test
    fun lowersQualityUntilUnderLimit() {
        val tried = mutableListOf<Int>()
        // Pretend each quality point costs 40 KB: q85 = 3.4 MB, q50 = 2.0 MB.
        val result = ImageSizing.encodeUnderLimit(encode = { q -> tried += q; q * 40_000L }, sizeOf = { it })
        assertEquals(listOf(85, 80, 75, 70, 65, 60, 55, 50), tried)
        assertEquals(2_000_000L, result)
    }

    @Test
    fun stopsAtMinimumQuality() {
        val result = ImageSizing.encodeUnderLimit(encode = { q -> q * 100_000L }, sizeOf = { it })
        assertEquals(5_000_000L, result) // quality 50 is the floor even if still too big
    }
}
