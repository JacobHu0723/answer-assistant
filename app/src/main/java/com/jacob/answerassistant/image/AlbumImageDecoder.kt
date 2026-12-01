package com.jacob.answerassistant.image

import android.graphics.Bitmap
import android.net.Uri

/**
 * Decodes a picked image URI into a bitmap (R60).
 *
 * The implementation applies EXIF orientation and downscales the image so its long side is at
 * most [maxLongSide] before allocating pixels. Returns null when the image cannot be read; a
 * bitmap returned here is owned by the caller and must not be recycled by the decoder.
 */
interface AlbumImageDecoder {

    suspend fun decode(uri: Uri, maxLongSide: Int = 4096): Bitmap?
}
