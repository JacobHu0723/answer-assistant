package com.jacob.answerassistant.capture

/**
 * Hides app-owned floating UI while the screen is captured. Implemented by the overlay module
 * (Task 9).
 */
interface CaptureBlocker {
    suspend fun hideForCapture()
    fun restoreAfterCapture()
}
