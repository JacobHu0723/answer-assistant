package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import android.media.projection.MediaProjection
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Android 14+ grants exactly one VirtualDisplay per MediaProjection: a second
 * `createVirtualDisplay()` throws SecurityException and tears the projection down. Asking for the
 * next question from the answer panel therefore has to reuse the live session instead of opening
 * a new one — otherwise screen recording stops after the first answer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaProjectionScreenCaptureEngineTest {

    private class FakeSession : ProjectionCaptureSession {
        val bitmap: Bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        var closed = false
        var grabs = 0
        val grabSizes = mutableListOf<Pair<Int, Int>>()

        override fun grab(width: Int, height: Int): Bitmap? {
            grabs++
            grabSizes += width to height
            return bitmap
        }

        override fun close() {
            closed = true
        }
    }

    private val created = mutableListOf<FakeSession>()
    private val openedWith = mutableListOf<Pair<Int, Int>>()
    private val factory = ProjectionCaptureSessionFactory { _, width, height ->
        openedWith += width to height
        FakeSession().also { created += it }
    }

    private fun engine() = MediaProjectionScreenCaptureEngine(factory)

    @Test
    fun consecutive_captures_reuse_the_same_projection_session() {
        val projection = mockk<MediaProjection>(relaxed = true)
        val engine = engine()

        engine.capture(projection, 1080, 2400)
        engine.capture(projection, 1080, 2400)

        assertThat(created).hasSize(1)
        assertThat(created.single().grabs).isEqualTo(2)
        assertThat(created.single().closed).isFalse()
    }

    @Test
    fun a_new_projection_replaces_the_previous_session() {
        val first = mockk<MediaProjection>(relaxed = true)
        val second = mockk<MediaProjection>(relaxed = true)
        val engine = engine()

        engine.capture(first, 1080, 2400)
        engine.capture(second, 1080, 2400)

        assertThat(created).hasSize(2)
        assertThat(created[0].closed).isTrue()
        assertThat(created[1].closed).isFalse()
    }

    @Test
    fun a_size_change_reuses_the_session_and_passes_the_new_size_to_the_grab() {
        val projection = mockk<MediaProjection>(relaxed = true)
        val engine = engine()

        engine.capture(projection, 1080, 2400)
        engine.capture(projection, 1440, 3200)

        // Opening a second display is exactly what Android 14 forbids, so the session is kept and
        // resized instead.
        assertThat(created).hasSize(1)
        assertThat(created.single().closed).isFalse()
        assertThat(created.single().grabSizes)
            .containsExactly(1080 to 2400, 1440 to 3200).inOrder()
        assertThat(openedWith).containsExactly(1080 to 2400)
    }

    @Test
    fun releasing_a_projection_closes_only_its_session() {
        val first = mockk<MediaProjection>(relaxed = true)
        val second = mockk<MediaProjection>(relaxed = true)
        val engine = engine()
        engine.capture(first, 1080, 2400)

        engine.release(first)

        assertThat(created.single().closed).isTrue()

        engine.capture(second, 1080, 2400)
        assertThat(created).hasSize(2)
        assertThat(created[1].closed).isFalse()
    }

    @Test
    fun an_invalid_size_does_not_open_a_session() {
        val projection = mockk<MediaProjection>(relaxed = true)

        assertThat(engine().capture(projection, 0, 2400)).isNull()
        assertThat(created).isEmpty()
    }
}
