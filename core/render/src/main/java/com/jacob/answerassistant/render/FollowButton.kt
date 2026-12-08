package com.jacob.answerassistant.render

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.AppColors
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/** Test tag for the explicit follow control. */
const val FOLLOW_BUTTON_TAG = "answer_follow"

/**
 * The prototype's `.follow-pill`: a 40dp opaque circle with a down chevron, centred at the bottom
 * of the answer and floating over the text. It is shown only while the reader has scrolled away
 * from the newest line.
 *
 * [visible] drives opacity and a 6dp lift, both through `graphicsLayer` so showing the control
 * never triggers layout. The node stays composed until the exit animation reaches zero.
 */
@Composable
internal fun FollowButton(
    visible: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val reducedMotion = rememberReducedMotion()
    val liftPx = with(LocalDensity.current) { LIFT_DP.roundToPx() }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(FADE_MS, easing = Tokens.EaseOut),
        label = "followButtonProgress",
    )
    if (!visible && progress == 0f) return

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) PRESSED_SCALE else 1f,
        animationSpec = if (reducedMotion) snap() else tween(PRESS_MS),
        label = "followButtonPressScale",
    )

    Box(
        modifier = modifier
            .size(BUTTON_SIZE)
            .graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * liftPx
                scaleX = pressScale
                scaleY = pressScale
            }
            .drawBehind {
                // The prototype's `box-shadow: 0 8px 20px rgba(120, 66, 86, .16)`. A platform
                // elevation shadow is too faint at this size and follows the virtual light
                // instead of a fixed downward offset, so the drop shadow is painted here.
                val centre = Offset(size.width / 2f, size.height / 2f + SHADOW_OFFSET.toPx())
                val radius = size.minDimension / 2f + SHADOW_SPREAD.toPx()
                val shadow = followShadowColor(colors)
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to shadow,
                            0.62f to shadow,
                            0.82f to shadow.copy(alpha = shadow.alpha * 0.45f),
                            1f to shadow.copy(alpha = 0f),
                        ),
                        center = centre,
                        radius = radius,
                    ),
                    radius = radius,
                    center = centre,
                )
            }
            .clip(CircleShape)
            .background(colors.cardSolid)
            .border(width = 1.dp, color = colors.line, shape = CircleShape)
            .clickable(
                // The node stays composed through the exit animation, but it is already fading:
                // a tap on it would resume following for a control the reader can barely see.
                enabled = visible,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(FOLLOW_BUTTON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = AnswerIcons.ChevronDown,
            contentDescription = contentDescription,
            tint = colors.accent,
            modifier = Modifier.size(ICON_SIZE),
        )
    }
}

private const val FADE_MS = 160
private const val PRESS_MS = 120
private const val PRESSED_SCALE = 0.92f
private val BUTTON_SIZE = 40.dp
private val ICON_SIZE = 18.dp

/** The prototype's `0 8px 20px rgba(120, 66, 86, .16)`, painted as a radial falloff. */
private val SHADOW_OFFSET = 8.dp
private val SHADOW_SPREAD = 12.dp
private const val SHADOW_ALPHA = 0.16f

/**
 * The drop shadow's colour for the current theme. The prototype's fixed `rgba(120, 66, 86, .16)`
 * is a light-theme value: composited over the dark panel's `#241A20` it lands within one level of
 * the surface and reads as nothing. Dark uses the palette's black shadow instead — the same one
 * every other dark surface in the app casts — at the weight the prototype gives its dark shadows,
 * because a dark panel needs a stronger shadow than a near-white one to show any depth at all.
 */
internal fun followShadowColor(colors: AppColors): Color =
    if (colors.isDark) {
        colors.shadow.copy(alpha = SHADOW_ALPHA_DARK)
    } else {
        colors.shadow.copy(alpha = SHADOW_ALPHA)
    }

/** The prototype's `--shadow: 0 14px 38px rgba(0, 0, 0, .50)`, toned down for a 12dp spread. */
private const val SHADOW_ALPHA_DARK = 0.30f

/** The prototype's `translateY(6px)` to `translateY(0)` on show. */
private val LIFT_DP = 6.dp
