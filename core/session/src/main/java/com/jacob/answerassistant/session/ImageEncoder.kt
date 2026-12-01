package com.jacob.answerassistant.session

import android.graphics.Bitmap

/**
 * Encodes a screenshot for the multimodal request.
 *
 * The production implementation ([AndroidImageEncoder]) downscales, compresses and
 * Base64-encodes; tests use a fake so they never touch the Android graphics stack.
 */
interface ImageEncoder {

    /** Returns raw Base64 JPEG (no data-URL prefix) for [bitmap]. */
    fun toBase64Jpeg(bitmap: Bitmap, maxLongSide: Int = DEFAULT_MAX_LONG_SIDE): String

    companion object {
        const val DEFAULT_MAX_LONG_SIDE = 1600
    }
}
