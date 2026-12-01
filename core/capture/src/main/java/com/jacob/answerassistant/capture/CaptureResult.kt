package com.jacob.answerassistant.capture

import android.graphics.Bitmap

/** Outcome of a single screenshot attempt. */
sealed interface CaptureResult {
    data class Success(val bitmap: Bitmap) : CaptureResult
    data object BlackFrame : CaptureResult
    data class Failure(val message: String) : CaptureResult
}
