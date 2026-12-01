package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import kotlin.math.max

/**
 * Detects frames that contain no visible content (for example pages protected by FLAG_SECURE).
 *
 * The bitmap is sampled on a [SAMPLE_STEP] pixel grid. A frame counts as black when its mean
 * luminance is below [threshold] (and below the hard [MIN_BLACK_LEVEL] floor of 8/255, matching the
 * capture spec) and the luminance variance is negligible.
 */
object BlackFrameDetector {

    private const val SAMPLE_STEP = 16
    private const val MIN_BLACK_LEVEL = 8f / 255f
    private const val MAX_VARIANCE = 0.001f

    /**
     * @param threshold normalized mean-luminance cutoff in the 0..1 range.
     */
    fun isBlack(bitmap: Bitmap, threshold: Float = 0.02f): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0) return true
        val meanLimit = max(threshold, MIN_BLACK_LEVEL)

        var samples = 0
        var sum = 0f
        var sumOfSquares = 0f
        var x = 0
        while (x < bitmap.width) {
            var y = 0
            while (y < bitmap.height) {
                val luminance = luminanceOf(bitmap.getPixel(x, y))
                sum += luminance
                sumOfSquares += luminance * luminance
                samples++
                y += SAMPLE_STEP
            }
            x += SAMPLE_STEP
        }
        if (samples == 0) return true

        val mean = sum / samples
        val variance = sumOfSquares / samples - mean * mean
        return mean < meanLimit && variance < MAX_VARIANCE
    }

    private fun luminanceOf(color: Int): Float {
        val alpha = (color ushr 24) and 0xFF
        if (alpha == 0) return 0f
        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF
        return (0.299f * red + 0.587f * green + 0.114f * blue) / 255f
    }
}
