package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import android.media.projection.MediaProjection
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaptureControllerTest {

    private val projection: MediaProjection = mockk(relaxed = true)
    private val calls = mutableListOf<String>()
    private var requestedSize: Pair<Int, Int>? = null

    private val blocker = object : CaptureBlocker {
        override suspend fun hideForCapture(): Boolean {
            calls += "hide"
            return true
        }

        override fun restoreAfterCapture() {
            calls += "restore"
        }
    }

    private val frameWaiter = object : FrameWaiter {
        override suspend fun awaitFrames(count: Int) {
            calls += "await:$count"
        }
    }

    private fun bitmap(width: Int, height: Int, color: Int = 0xFFFFFFFF.toInt()): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(width * height) { color }, 0, width, 0, 0, width, height)
        }

    private fun engineReturning(bitmap: Bitmap?, block: () -> Unit = {}) = object : ScreenCaptureEngine {
        override fun capture(projection: MediaProjection, width: Int, height: Int): Bitmap? {
            calls += "capture"
            requestedSize = width to height
            block()
            return bitmap
        }
    }

    private fun newController(engine: ScreenCaptureEngine): CaptureController =
        CaptureController(engine, blocker, frameWaiter)

    @Test
    fun capture_hides_then_restores() = runTest {
        val result = newController(engineReturning(bitmap(3200, 1600)))
            .capture(projection, 1080, 2400)

        assertTrue(result is CaptureResult.Success)
        assertThat(calls).containsExactly("hide", "await:2", "capture", "restore").inOrder()
        assertThat(requestedSize).isEqualTo(1080 to 2400)
    }

    @Test
    fun successful_capture_is_scaled_to_1600_long_side() = runTest {
        val result = newController(engineReturning(bitmap(3200, 1600)))
            .capture(projection, 1080, 2400)

        val success = result as CaptureResult.Success
        assertThat(success.bitmap.width).isEqualTo(1600)
        assertThat(success.bitmap.height).isEqualTo(800)
    }

    @Test
    fun null_engine_result_returns_failure_and_restores() = runTest {
        val result = newController(engineReturning(null)).capture(projection, 1080, 2400)

        assertTrue(result is CaptureResult.Failure)
        assertThat((result as CaptureResult.Failure).message).isNotEmpty()
        assertThat(calls).containsExactly("hide", "await:2", "capture", "restore").inOrder()
    }

    @Test
    fun black_frame_returns_black_frame_and_restores() = runTest {
        val result = newController(engineReturning(bitmap(1080, 2400, color = 0xFF000000.toInt())))
            .capture(projection, 1080, 2400)

        assertThat(result).isEqualTo(CaptureResult.BlackFrame)
        assertThat(calls).containsExactly("hide", "await:2", "capture", "restore").inOrder()
    }

    @Test
    fun engine_exception_returns_failure_and_restores() = runTest {
        val throwingEngine = object : ScreenCaptureEngine {
            override fun capture(projection: MediaProjection, width: Int, height: Int): Bitmap? {
                calls += "capture"
                throw IllegalStateException("virtual display failed")
            }
        }

        val result = newController(throwingEngine).capture(projection, 1080, 2400)

        assertTrue(result is CaptureResult.Failure)
        assertThat((result as CaptureResult.Failure).message).contains("virtual display failed")
        assertThat(calls).containsExactly("hide", "await:2", "capture", "restore").inOrder()
    }

    @Test
    fun frames_are_awaited_before_the_engine_runs() = runTest {
        newController(engineReturning(bitmap(1080, 2400))).capture(projection, 1080, 2400)

        assertThat(calls.indexOf("await:2")).isLessThan(calls.indexOf("capture"))
        assertThat(calls.indexOf("capture")).isLessThan(calls.indexOf("restore"))
    }

    @Test
    fun capture_fails_without_capturing_when_the_overlay_cannot_hide() = runTest {
        val failingBlocker = object : CaptureBlocker {
            override suspend fun hideForCapture(): Boolean {
                calls += "hide"
                return false
            }

            override fun restoreAfterCapture() {
                calls += "restore"
            }
        }
        val engine = engineReturning(bitmap(1080, 2400))

        val result = CaptureController(engine, failingBlocker, frameWaiter)
            .capture(projection, 1080, 2400)

        // A screenshot that might contain the overlay must never be taken: no frame wait, no
        // engine call. The overlay is restored so the user is not left without UI.
        assertThat(result).isEqualTo(CaptureResult.Failure("Overlay hide failed"))
        assertThat(calls).containsExactly("hide", "restore").inOrder()
    }
}
