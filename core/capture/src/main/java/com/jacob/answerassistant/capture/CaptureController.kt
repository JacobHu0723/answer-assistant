package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import android.media.projection.MediaProjection
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Orchestrates one screenshot: hide the overlay, let the system render a few clean frames, capture,
 * reject protected (black) frames, scale the result, and always restore the overlay.
 */
class CaptureController @Inject constructor(
    private val engine: ScreenCaptureEngine,
    private val blocker: CaptureBlocker,
    private val frameWaiter: FrameWaiter,
) {

    /** Engine output is converted off the main thread. */
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    suspend fun capture(projection: MediaProjection, width: Int, height: Int): CaptureResult {
        // A screenshot must never contain the pill or panel. If the overlay cannot be confirmed
        // hidden, restore it and fail instead of capturing a screen that may show our own UI.
        if (!blocker.hideForCapture()) {
            blocker.restoreAfterCapture()
            return CaptureResult.Failure("Overlay hide failed")
        }
        return try {
            frameWaiter.awaitFrames(AWAITED_FRAMES)
            delay(SETTLE_DELAY_MS)

            // Reading a full-screen bitmap and scanning/downscaling it belongs on the IO thread:
            // this work is part of the 300 ms capture budget and must not block main.
            val outcome = withContext(ioDispatcher) {
                val bitmap = engine.capture(projection, width, height)
                    ?: return@withContext CaptureOutcome.NoFrame
                if (BlackFrameDetector.isBlack(bitmap)) {
                    bitmap.recycle()
                    CaptureOutcome.BlackFrame
                } else {
                    val scaled = ImageScaler.downscale(bitmap, MAX_LONG_SIDE)
                    if (scaled !== bitmap) bitmap.recycle()
                    CaptureOutcome.Success(scaled)
                }
            }
            when (outcome) {
                CaptureOutcome.NoFrame -> CaptureResult.Failure("Screen capture returned no frame")
                CaptureOutcome.BlackFrame -> CaptureResult.BlackFrame
                is CaptureOutcome.Success -> CaptureResult.Success(outcome.bitmap)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            CaptureResult.Failure(error.message ?: error::class.java.simpleName)
        } finally {
            blocker.restoreAfterCapture()
        }
    }

    private sealed interface CaptureOutcome {
        data object NoFrame : CaptureOutcome
        data object BlackFrame : CaptureOutcome
        data class Success(val bitmap: Bitmap) : CaptureOutcome
    }

    private companion object {
        const val AWAITED_FRAMES = 2
        const val SETTLE_DELAY_MS = 80L
        const val MAX_LONG_SIDE = 1600
    }
}
