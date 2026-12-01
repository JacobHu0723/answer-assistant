package com.jacob.answerassistant.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Captures frames by mirroring the [MediaProjection] into an [ImageReader] through a
 * [VirtualDisplay]. [capture] is blocking and must not run on the main thread.
 */
@Singleton
class MediaProjectionScreenCaptureEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : ScreenCaptureEngine {

    override fun capture(projection: MediaProjection, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, MAX_IMAGES)
        var display: VirtualDisplay? = null
        var image: Image? = null
        try {
            display = projection.createVirtualDisplay(
                VIRTUAL_DISPLAY_NAME,
                width,
                height,
                context.resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                null,
            )
            image = awaitImage(reader) ?: return null
            return image.toBitmap()
        } finally {
            image?.close()
            display?.release()
            reader.close()
        }
    }

    /** Polls for the first frame, giving up after [IMAGE_TIMEOUT_MS]. */
    private fun awaitImage(reader: ImageReader): Image? {
        val deadline = SystemClock.uptimeMillis() + IMAGE_TIMEOUT_MS
        while (SystemClock.uptimeMillis() < deadline) {
            reader.acquireLatestImage()?.let { return it }
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        return null
    }

    private fun Image.toBitmap(): Bitmap {
        val plane = planes[0]
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = (rowStride - pixelStride * width).coerceAtLeast(0)
        val paddedWidth = width + rowPadding / pixelStride

        val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        plane.buffer.rewind()
        padded.copyPixelsFromBuffer(plane.buffer)
        if (paddedWidth == width) return padded

        return Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
    }

    private companion object {
        const val VIRTUAL_DISPLAY_NAME = "answer-assistant-capture"
        const val MAX_IMAGES = 2
        const val IMAGE_TIMEOUT_MS = 2_000L
        const val POLL_INTERVAL_MS = 5L
    }
}
