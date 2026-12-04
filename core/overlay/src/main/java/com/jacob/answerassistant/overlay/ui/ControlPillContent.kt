package com.jacob.answerassistant.overlay.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/** Test tag of the pill's capture button. */
const val PILL_CAPTURE_TAG = "overlay_capture"

/** Test tag of the pill's exit button. */
const val PILL_EXIT_TAG = "overlay_exit"

/**
 * Content of the floating control pill, matching the prototype's `.scan-pill`: a 29dp-radius
 * glass capsule with 7dp padding holding a 46dp accent capture circle and a 46dp ghost exit
 * circle, 8dp apart.
 *
 * Gestures and window movement are handled by [com.jacob.answerassistant.overlay.ControlPillWindow].
 */
@Composable
fun ControlPillContent(
    onCapture: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(Tokens.PillRadius)

    Row(
        modifier = modifier
            .shadow(
                elevation = Tokens.GlassShadowElevation,
                shape = shape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(shape)
            // Overlay windows cannot blur what is behind them, so the pill is opaque rather than
            // letting the other app show through.
            .background(glass.opaqueFill)
            .border(width = Tokens.GlassBorderWidth, color = colors.line, shape = shape)
            .padding(Tokens.PillPadding)
            .semantics { contentDescription = "识屏控制" }
            .testTag("overlay_pill"),
        horizontalArrangement = Arrangement.spacedBy(Tokens.PillGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillActionButton(
            icon = AnswerIcons.Capture,
            contentDescription = "识屏",
            tag = PILL_CAPTURE_TAG,
            tint = colors.onAccent,
            background = colors.accentFill,
            accentShadow = true,
            onClick = onCapture,
        )
        PillActionButton(
            icon = AnswerIcons.Exit,
            contentDescription = "退出识屏",
            tag = PILL_EXIT_TAG,
            tint = colors.text,
            background = colors.chip,
            accentShadow = false,
            onClick = onExit,
        )
    }
}

/** `.scan-btn`: a 46dp circle with a 21dp stroke glyph, `:active { transform: scale(.93) }`. */
@Composable
private fun PillActionButton(
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    tint: Color,
    background: Color,
    accentShadow: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = tween(durationMillis = Tokens.PressDurationMs),
        label = "pillActionPressScale",
    )

    Box(
        modifier = Modifier
            .size(Tokens.PillButtonSize)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(
                if (accentShadow) {
                    Modifier.shadow(
                        elevation = 6.dp,
                        shape = RoundedCornerShape(Tokens.PillButtonSize / 2),
                        clip = false,
                        ambientColor = colors.accent.copy(alpha = 0.4f),
                        spotColor = colors.accent.copy(alpha = 0.4f),
                    )
                } else {
                    Modifier
                },
            )
            .clip(RoundedCornerShape(Tokens.PillButtonSize / 2))
            .background(background)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}
