package com.jacob.answerassistant.overlay

import android.view.animation.Interpolator
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/**
 * Motion constants for the floating answer panel (Spec §8.2, §12.5; R67-R69).
 *
 * Entrance and exit are symmetric 240ms strong ease-out transitions on alpha and scale only; the
 * window is attached at its final size, so no layout size is ever animated. Reduced motion keeps
 * the alpha fade and drops the scale (R69). A successful capture flashes a 180ms edge highlight,
 * which is a color/alpha transition and therefore stays even under reduced motion.
 */
object PanelMotion {

    /** Duration of both the entrance and the symmetric exit. */
    const val EnterExitDurationMs = 240

    /** Total duration of the capture edge highlight, split evenly between rise and fall. */
    const val CaptureHighlightDurationMs = 180

    // Cubic-bezier(0.23, 1, 0.32, 1): the spec's strong ease-out.
    const val EasingX1 = 0.23f
    const val EasingY1 = 1f
    const val EasingX2 = 0.32f
    const val EasingY2 = 1f

    /** Entrance starts here; it never starts from scale 0 (Spec §12.5). */
    const val EnterStartScale = 0.95f

    /** Exit ends here, symmetric with the entrance. */
    const val ExitEndScale = 0.95f

    const val FullScale = 1f

    /** Compose-side curve for the parts of the motion owned by Compose. */
    val EaseOut: Easing = CubicBezierEasing(EasingX1, EasingY1, EasingX2, EasingY2)

    /**
     * Scale the entrance starts from. Reduced motion keeps the panel at its final size and only
     * fades alpha.
     */
    fun enterScale(reducedMotion: Boolean): Float =
        if (reducedMotion) FullScale else EnterStartScale

    /**
     * Scale the exit animates to. Reduced motion keeps the panel at its final size and only
     * fades alpha.
     */
    fun exitScale(reducedMotion: Boolean): Float =
        if (reducedMotion) FullScale else ExitEndScale

    /** Platform interpolator for the window-root [android.view.ViewPropertyAnimator]s. */
    fun viewInterpolator(): Interpolator =
        PathInterpolator(EasingX1, EasingY1, EasingX2, EasingY2)
}

/**
 * Monotonic token the controller bumps when a capture succeeds, so [AnswerPanelContent] can
 * flash its edge highlight. Pure so the channel is unit-tested without a device.
 */
class FlashTokenCounter {

    var token: Int = 0
        private set

    /** Advances the token and returns the new value. */
    fun bump(): Int {
        token += 1
        return token
    }
}
