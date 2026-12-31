package com.jacob.answerassistant.ui.feedback

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import com.jacob.answerassistant.designsystem.theme.Tokens

// Fade through the shared mesh so text never stacks on translucent cards.
internal fun feedbackEnter(forward: Boolean, reduced: Boolean): EnterTransition {
    if (reduced) return EnterTransition.None
    return slideInHorizontally(tween(Tokens.ScreenEnterDurationMs, 45, Tokens.EaseOut)) {
        if (forward) it / 9 else -it / 14
    } + fadeIn(tween(145, 65))
}

internal fun feedbackExit(forward: Boolean, reduced: Boolean): ExitTransition {
    if (reduced) return ExitTransition.None
    return slideOutHorizontally(tween(Tokens.SelectionDurationMs, easing = Tokens.EaseOut)) {
        if (forward) -it / 14 else it / 9
    } + fadeOut(tween(95, easing = LinearEasing))
}
