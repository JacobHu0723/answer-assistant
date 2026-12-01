package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import kotlin.math.roundToInt

/** Scales screenshots down so they fit the model's image budget. */
object ImageScaler {

    /**
     * Returns [bitmap] unchanged when its long side is at most [maxLongSide], otherwise a scaled
     * copy whose long side is exactly [maxLongSide] with the aspect ratio preserved.
     */
    fun downscale(bitmap: Bitmap, maxLongSide: Int = 1600): Bitmap {
        require(maxLongSide > 0) { "maxLongSide must be positive" }
        val longSide = maxOf(bitmap.width, bitmap.height)
        if (longSide <= maxLongSide) return bitmap

        val scale = maxLongSide.toFloat() / longSide
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }
}
