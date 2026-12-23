package com.restorationai.android.sync.core

import kotlin.math.max
import kotlin.math.roundToInt

/** Size math for photo compression: long edge <= 2048 px and JPEG <= 2 MB before upload. */
object ImageSizing {
    const val MAX_LONG_EDGE = 2048
    const val MAX_BYTES = 2_000_000L

    /** Output size keeping the aspect ratio, never upscaling. */
    fun targetSize(width: Int, height: Int, maxLongEdge: Int = MAX_LONG_EDGE): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Image has no size" }
        val longEdge = max(width, height)
        if (longEdge <= maxLongEdge) return width to height
        val scale = maxLongEdge.toDouble() / longEdge
        return max(1, (width * scale).roundToInt()) to max(1, (height * scale).roundToInt())
    }

    /** Largest power-of-two decode sample size that still leaves the long edge >= maxLongEdge. */
    fun inSampleSize(width: Int, height: Int, maxLongEdge: Int = MAX_LONG_EDGE): Int {
        var sample = 1
        val longEdge = max(width, height)
        while (longEdge / (sample * 2) >= maxLongEdge) sample *= 2
        return sample
    }

    /**
     * Encodes at quality 85, stepping down by 5 to 50 until the result fits in maxBytes.
     * Returns the smallest attempt if even quality 50 is too big.
     */
    fun <T> encodeUnderLimit(
        maxBytes: Long = MAX_BYTES,
        startQuality: Int = 85,
        minQuality: Int = 50,
        step: Int = 5,
        encode: (quality: Int) -> T,
        sizeOf: (T) -> Long
    ): T {
        var quality = startQuality
        var result = encode(quality)
        while (sizeOf(result) > maxBytes && quality - step >= minQuality) {
            quality -= step
            result = encode(quality)
        }
        return result
    }
}
