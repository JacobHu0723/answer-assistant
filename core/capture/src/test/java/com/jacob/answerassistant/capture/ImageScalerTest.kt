package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImageScalerTest {

    private fun bitmap(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    @Test
    fun wide_bitmap_is_scaled_to_1600_long_side() {
        val scaled = ImageScaler.downscale(bitmap(3200, 1600))
        assertThat(scaled.width).isEqualTo(1600)
        assertThat(scaled.height).isEqualTo(800)
    }

    @Test
    fun tall_bitmap_is_scaled_to_1600_long_side() {
        val scaled = ImageScaler.downscale(bitmap(1000, 3000))
        assertThat(scaled.height).isEqualTo(1600)
        assertThat(scaled.width).isEqualTo(533)
    }

    @Test
    fun bitmap_within_limit_is_returned_unchanged() {
        val original = bitmap(800, 600)
        assertThat(ImageScaler.downscale(original)).isSameInstanceAs(original)
    }

    @Test
    fun bitmap_exactly_at_limit_is_returned_unchanged() {
        val original = bitmap(1600, 900)
        assertThat(ImageScaler.downscale(original)).isSameInstanceAs(original)
    }

    @Test
    fun custom_long_side_is_respected() {
        val scaled = ImageScaler.downscale(bitmap(2000, 1000), maxLongSide = 800)
        assertThat(scaled.width).isEqualTo(800)
        assertThat(scaled.height).isEqualTo(400)
    }

    @Test
    fun aspect_ratio_is_preserved_with_rounding() {
        val scaled = ImageScaler.downscale(bitmap(1080, 2400))
        assertThat(scaled.width).isEqualTo(720)
        assertThat(scaled.height).isEqualTo(1600)
    }
}
