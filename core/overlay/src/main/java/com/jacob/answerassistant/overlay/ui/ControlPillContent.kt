package com.jacob.answerassistant.overlay.ui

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.component.buttonFace
import com.jacob.answerassistant.designsystem.component.buttonPress
import com.jacob.answerassistant.designsystem.component.raisedSurface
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
            // Overlay windows need an opaque base to keep other apps from showing through.
            .raisedSurface(shape, glass.opaqueFill, Tokens.GlassShadowElevation)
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
            onClick = onCapture,
        )
        PillActionButton(
            icon = AnswerIcons.Exit,
            contentDescription = "退出识屏",
            tag = PILL_EXIT_TAG,
            tint = colors.text,
            background = null,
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
    background: Color?,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        modifier = Modifier
            .size(Tokens.PillButtonSize)
            .buttonPress(pressed, pressedScale = 0.93f)
            .buttonFace(RoundedCornerShape(50), pressed, tint = background, elevation = 3.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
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
