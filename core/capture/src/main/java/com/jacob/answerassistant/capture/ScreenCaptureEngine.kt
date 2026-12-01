package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import android.media.projection.MediaProjection

/**
 * Grabs a single frame from a [MediaProjection]. Implementations block the calling thread; callers
 * are responsible for dispatching to a background thread.
 */
interface ScreenCaptureEngine {
    fun capture(projection: MediaProjection, width: Int, height: Int): Bitmap?
}
