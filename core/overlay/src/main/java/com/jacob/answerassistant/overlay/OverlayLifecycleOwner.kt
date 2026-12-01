package com.jacob.answerassistant.overlay

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * Lifecycle and saved-state owner for a [androidx.compose.ui.platform.ComposeView] hosted in a
 * WindowManager window.
 *
 * Overlay views are not attached to an Activity, so Compose needs an owner supplied through
 * [androidx.lifecycle.ViewTreeLifecycleOwner] and [androidx.savedstate.ViewTreeSavedStateRegistryOwner].
 * The owner is RESUMED for as long as the window is shown and DESTROYED when the window is removed,
 * which disposes the composition (R31).
 */
internal class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    init {
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    /** Marks the owner destroyed so Compose disposes the window content. Idempotent. */
    fun destroy() {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
    }
}
