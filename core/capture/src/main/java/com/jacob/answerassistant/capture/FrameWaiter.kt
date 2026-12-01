package com.jacob.answerassistant.capture

import android.view.Choreographer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Lets the overlay disappear and the window manager re-compose before a frame is captured. */
interface FrameWaiter {
    suspend fun awaitFrames(count: Int)
}

/** Production [FrameWaiter] that suspends until [Choreographer] reports rendered frames. */
@Singleton
class ChoreographerFrameWaiter @Inject constructor() : FrameWaiter {

    override suspend fun awaitFrames(count: Int) {
        if (count <= 0) return
        // Choreographer is bound to a Looper; always post from the main thread.
        withContext(Dispatchers.Main.immediate) {
            repeat(count) { awaitNextFrame() }
        }
    }

    private suspend fun awaitNextFrame() = suspendCancellableCoroutine { continuation ->
        Choreographer.getInstance().postFrameCallback {
            if (continuation.isActive) continuation.resume(Unit)
        }
    }
}
