package com.jacob.answerassistant.session

import android.graphics.Bitmap
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Encodes a bitmap as a JPEG whose long side is at most [maxLongSide], quality
 * [JPEG_QUALITY], and returns it as raw Base64. The caller's bitmap is not recycled.
 */
class AndroidImageEncoder : ImageEncoder {

    override fun toBase64Jpeg(bitmap: Bitmap, maxLongSide: Int): String {
        val longSide = maxOf(bitmap.width, bitmap.height)
        val scaled = if (longSide <= maxLongSide) {
            bitmap
        } else {
            val ratio = maxLongSide.toFloat() / longSide
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                true,
            )
        }

        val output = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        if (scaled !== bitmap) scaled.recycle()
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }

    private companion object {
        const val JPEG_QUALITY = 85
    }
}
