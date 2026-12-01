package com.jacob.answerassistant.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [AlbumImageDecoder] backed by the platform [ImageDecoder] (API 29+).
 *
 * EXIF orientation is applied by the platform. The target size is set from the header before
 * pixels are allocated, so an oversized photo never fully decodes into memory. The software
 * allocator keeps the result JPEG-encodable without a GPU readback.
 */
class AndroidAlbumImageDecoder @Inject constructor(
    @ApplicationContext private val context: Context,
) : AlbumImageDecoder {

    override suspend fun decode(uri: Uri, maxLongSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val width = info.size.width
                val height = info.size.height
                val longSide = maxOf(width, height)
                if (longSide > maxLongSide) {
                    val scale = maxLongSide.toFloat() / longSide
                    decoder.setTargetSize(
                        (width * scale).roundToInt().coerceAtLeast(1),
                        (height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } catch (_: Exception) {
            // An unreadable or corrupt pick is reported inline by the caller; an
            // OutOfMemoryError is not an Exception and propagates for its own error message.
            null
        }
    }
}
