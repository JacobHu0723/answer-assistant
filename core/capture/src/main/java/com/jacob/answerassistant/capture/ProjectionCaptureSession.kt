package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import android.media.projection.MediaProjection

/**
 * One live capture session for a [MediaProjection]: a single VirtualDisplay mirroring the screen
 * into an image surface.
 *
 * Android 14+ allows a projection to create exactly one VirtualDisplay for its whole life — a
 * second `createVirtualDisplay()` throws and stops the recording. The session is therefore opened
 * once per projection and reused; a size change resizes the existing display instead of opening a
 * new one.
 */
interface ProjectionCaptureSession {
    /** Blocks until a frame at [width]x[height] is available, or returns null when none arrived. */
    fun grab(width: Int, height: Int): Bitmap?

    /** Releases the display and its surface. The projection itself is left alone. */
    fun close()
}

/** Opens a [ProjectionCaptureSession]; extracted so the engine's reuse rule is testable on the JVM. */
fun interface ProjectionCaptureSessionFactory {
    fun open(projection: MediaProjection, width: Int, height: Int): ProjectionCaptureSession
}
