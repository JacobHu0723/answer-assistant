package com.jacob.answerassistant.capture

import android.graphics.Bitmap
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlackFrameDetectorTest {

    private fun solidBitmap(color: Int, width: Int = 1080, height: Int = 2400): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(IntArray(width * height) { color }, 0, width, 0, 0, width, height)
        }

    /**
     * A white page with dark "glyph" strokes in the middle. Pixels are written directly so the
     * test does not depend on the Robolectric canvas rasterizer.
     */
    private fun textBitmap(): Bitmap {
        val width = 1080
        val height = 2400
        val bitmap = solidBitmap(0xFFFFFFFF.toInt(), width, height)
        val glyph = IntArray(60 * 18) { 0xFF000000.toInt() }
        for (line in 0 until 10) {
            val top = 300 + line * 120
            bitmap.setPixels(glyph, 0, 60, 180, top, 60, 18)
        }
        return bitmap
    }

    @Test
    fun solid_black_is_black() {
        assertTrue(BlackFrameDetector.isBlack(solidBitmap(0xFF000000.toInt())))
    }

    @Test
    fun near_black_without_content_is_black() {
        assertTrue(BlackFrameDetector.isBlack(solidBitmap(0xFF050505.toInt())))
    }

    @Test
    fun text_on_white_is_not_black() {
        assertFalse(BlackFrameDetector.isBlack(textBitmap()))
    }

    @Test
    fun solid_white_is_not_black() {
        assertFalse(BlackFrameDetector.isBlack(solidBitmap(0xFFFFFFFF.toInt())))
    }

    @Test
    fun mostly_black_with_bright_region_is_not_black() {
        val bitmap = solidBitmap(0xFF000000.toInt())
        val bright = IntArray(400 * 400) { 0xFFFFFFFF.toInt() }
        bitmap.setPixels(bright, 0, 400, 300, 800, 400, 400)
        assertFalse(BlackFrameDetector.isBlack(bitmap))
    }

    @Test
    fun custom_threshold_is_respected() {
        // Luminance of #101010 is ~0.063, above the 0.02 default but below 0.1.
        val bitmap = solidBitmap(0xFF101010.toInt())
        assertFalse(BlackFrameDetector.isBlack(bitmap))
        assertTrue(BlackFrameDetector.isBlack(bitmap, threshold = 0.1f))
    }

    @Test
    fun tiny_bitmap_is_handled() {
        assertTrue(BlackFrameDetector.isBlack(solidBitmap(0xFF000000.toInt(), width = 1, height = 1)))
    }
}
