package com.jacob.answerassistant.capture

/**
 * Hides app-owned floating UI while the screen is captured. Implemented by the overlay module
 * (Task 9).
 */
interface CaptureBlocker {
    /**
     * Hides the app-owned floating UI for a screenshot. Returns true only when every visible
     * window confirmed it is hidden; a screenshot must not be taken on false.
     */
    suspend fun hideForCapture(): Boolean
    fun restoreAfterCapture()
}
