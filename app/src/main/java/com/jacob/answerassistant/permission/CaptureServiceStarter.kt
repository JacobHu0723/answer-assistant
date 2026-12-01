package com.jacob.answerassistant.permission

import android.content.Intent

/**
 * Starts and stops the foreground capture service. The ViewModel depends on this
 * interface so the service lifecycle is testable without a real context (R40).
 */
interface CaptureServiceStarter {

    /** Starts the media-projection foreground service with the permission result. */
    fun start(resultCode: Int, data: Intent)

    /** Stops the service; the projection is released in its `onDestroy`. */
    fun stop()
}
