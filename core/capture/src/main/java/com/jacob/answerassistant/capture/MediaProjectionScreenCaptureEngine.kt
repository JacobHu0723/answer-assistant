package com.jacob.answerassistant.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Captures frames by mirroring the [MediaProjection] into an [ImageReader] through a
 * [VirtualDisplay]. [capture] is blocking and must not run on the main thread.
 *
 * Android 14+ allows only one VirtualDisplay per MediaProjection, and asking for a second one
 * stops the projection. The display is therefore opened on the first capture and reused for every
 * later frame until the projection changes or [release] is called — otherwise 识屏 in the answer
 * panel would end the screen recording after the first question. A size change resizes the live
 * display instead of opening a new one.
 */
@Singleton
class MediaProjectionScreenCaptureEngine internal constructor(
    private val sessionFactory: ProjectionCaptureSessionFactory,
) : ScreenCaptureEngine {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        ProjectionCaptureSessionFactory { projection, width, height ->
            ImageReaderSession(context, projection, width, height)
        },
    )

    private var session: ProjectionCaptureSession? = null
    private var sessionProjection: MediaProjection? = null
    private var stopCallback: MediaProjection.Callback? = null

    override fun capture(projection: MediaProjection, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        return openSession(projection, width, height).grab(width, height)
    }

    /** Drops the session bound to [projection]; the projection itself is stopped by its owner. */
    fun release(projection: MediaProjection) {
        synchronized(this) {
            if (sessionProjection === projection) closeSessionLocked()
        }
    }

    private fun openSession(
        projection: MediaProjection,
        width: Int,
        height: Int,
    ): ProjectionCaptureSession = synchronized(this) {
        session?.let { if (sessionProjection === projection) return it }

        closeSessionLocked()
        val opened = sessionFactory.open(projection, width, height)
        val callback = object : MediaProjection.Callback() {
            override fun onStop() = release(projection)
        }
        runCatching { projection.registerCallback(callback, Handler(Looper.getMainLooper())) }
        session = opened
        sessionProjection = projection
        stopCallback = callback
        opened
    }

    private fun closeSessionLocked() {
        session?.let { runCatching { it.close() } }
        stopCallback?.let { callback ->
            sessionProjection?.let { projection ->
                runCatching { projection.unregisterCallback(callback) }
            }
        }
        session = null
        sessionProjection = null
        stopCallback = null
    }

    /** A VirtualDisplay mirroring one projection into an ImageReader, opened once and reused. */
    private class ImageReaderSession(
        private val context: Context,
        private val projection: MediaProjection,
        initialWidth: Int,
        initialHeight: Int,
    ) : ProjectionCaptureSession {

        private var reader: ImageReader =
            ImageReader.newInstance(initialWidth, initialHeight, PixelFormat.RGBA_8888, MAX_IMAGES)

        private val display: VirtualDisplay? = projection.createVirtualDisplay(
            VIRTUAL_DISPLAY_NAME,
            initialWidth,
            initialHeight,
            context.resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null,
        )

        private var width = initialWidth
        private var height = initialHeight

        @Volatile
        private var closed = false

        override fun grab(width: Int, height: Int): Bitmap? {
            if (closed) return null
            resizeIfNeeded(width, height)
            val image = awaitImage() ?: return null
            return try {
                image.toBitmap(width, height)
            } finally {
                image.close()
            }
        }

        /** A new size means a new ImageReader; the display is resized onto it, never recreated. */
        private fun resizeIfNeeded(targetWidth: Int, targetHeight: Int) {
            if (targetWidth == width && targetHeight == height) return
            val replacement =
                ImageReader.newInstance(targetWidth, targetHeight, PixelFormat.RGBA_8888, MAX_IMAGES)
            display?.resize(targetWidth, targetHeight, context.resources.displayMetrics.densityDpi)
            display?.surface = replacement.surface
            runCatching { reader.close() }
            reader = replacement
            width = targetWidth
            height = targetHeight
        }

        override fun close() {
            if (closed) return
            closed = true
            runCatching { display?.release() }
            runCatching { reader.close() }
        }

        /** Polls for the first frame, giving up after [IMAGE_TIMEOUT_MS]. */
        private fun awaitImage(): Image? {
            val deadline = SystemClock.uptimeMillis() + IMAGE_TIMEOUT_MS
            while (SystemClock.uptimeMillis() < deadline) {
                reader.acquireLatestImage()?.let { return it }
                SystemClock.sleep(POLL_INTERVAL_MS)
            }
            return null
        }

        private fun Image.toBitmap(targetWidth: Int, targetHeight: Int): Bitmap {
            val plane = planes[0]
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = (rowStride - pixelStride * targetWidth).coerceAtLeast(0)
            val paddedWidth = targetWidth + rowPadding / pixelStride

            val padded = Bitmap.createBitmap(paddedWidth, targetHeight, Bitmap.Config.ARGB_8888)
            plane.buffer.rewind()
            padded.copyPixelsFromBuffer(plane.buffer)
            if (paddedWidth == targetWidth) return padded

            return Bitmap.createBitmap(padded, 0, 0, targetWidth, targetHeight).also {
                padded.recycle()
            }
        }
    }

    private companion object {
        const val VIRTUAL_DISPLAY_NAME = "answer-assistant-capture"
        const val MAX_IMAGES = 2
        const val IMAGE_TIMEOUT_MS = 2_000L
        const val POLL_INTERVAL_MS = 5L
    }
}
