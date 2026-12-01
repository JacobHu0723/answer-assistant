package com.jacob.answerassistant.capture

import android.media.projection.MediaProjection
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide owner of the active [MediaProjection]. [CaptureService] sets and clears it (R26);
 * consumers observe [running] and read [projection] instead of keeping static globals.
 */
@Singleton
class CaptureSessionHolder @Inject constructor() {

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    @Volatile
    var projection: MediaProjection? = null
        private set

    fun start(projection: MediaProjection) {
        this.projection = projection
        _running.value = true
    }

    fun clear() {
        projection = null
        _running.value = false
    }
}
