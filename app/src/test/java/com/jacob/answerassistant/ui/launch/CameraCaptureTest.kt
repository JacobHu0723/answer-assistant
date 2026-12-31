package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CameraCaptureTest {
    @Test
    fun rotation_preserves_both_edges_of_the_full_image() {
        val original = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.BLUE)
        for (x in 0 until 16) for (y in 0 until 64) original.setPixel(x, y, Color.RED)
        val out = ByteArrayOutputStream()
        original.compress(Bitmap.CompressFormat.JPEG, 95, out)
        val bytes = out.toByteArray()
        val upright = decodeCameraJpeg(bytes, 90)
        assertThat(upright.width).isEqualTo(64)
        assertThat(upright.height).isEqualTo(128)
        assertThat(Color.red(upright.getPixel(32, 2))).isGreaterThan(220)
        assertThat(Color.blue(upright.getPixel(32, 125))).isGreaterThan(220)
        assertThat(decodeCameraJpeg(bytes, 0).width).isEqualTo(128)
        assertThat(Color.red(decodeCameraJpeg(bytes, 180).getPixel(125, 32))).isGreaterThan(220)
        assertThat(Color.red(decodeCameraJpeg(bytes, 270).getPixel(32, 125))).isGreaterThan(220)
    }

    @Test
    fun corrupt_capture_fails_before_submission() {
        assertThrows(IllegalArgumentException::class.java) { decodeCameraJpeg(byteArrayOf(0, 1), 0) }
    }
}
