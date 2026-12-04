package com.jacob.answerassistant.overlay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.overlay.DockSide

/** Test tag of the docked edge arrow (prototype `#edgeArrow`). */
const val EDGE_ARROW_TAG = "edge_arrow"

/**
 * The prototype's `.edge-arrow`: a glass tab flush with the screen edge that stands in for a
 * window the user docked there. Its rounded corners face away from the edge, the chevron points
 * inward, and pulling it inward widens the tab before the release expands the window
 * (`initArrowDrag`).
 *
 * Gestures beyond the tap live in [com.jacob.answerassistant.overlay.EdgeArrowWindow].
 */
@Composable
fun EdgeArrowContent(
    side: DockSide,
    width: Dp,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current
    val colors = LocalAppColors.current
    val shape = if (side == DockSide.Left) {
        RoundedCornerShape(topStart = 0.dp, topEnd = ARROW_RADIUS, bottomEnd = ARROW_RADIUS, bottomStart = 0.dp)
    } else {
        RoundedCornerShape(topStart = ARROW_RADIUS, topEnd = 0.dp, bottomEnd = 0.dp, bottomStart = ARROW_RADIUS)
    }

    Box(
        modifier = modifier
            .size(width = width, height = Tokens.EdgeArrowHeight)
            .shadow(
                elevation = Tokens.GlassShadowElevation,
                shape = shape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(shape)
            // Overlay windows cannot blur what is behind them, so the tab is opaque.
            .background(glass.opaqueFill)
            .border(width = Tokens.GlassBorderWidth, color = colors.line, shape = shape)
            .clickable(role = Role.Button, onClick = onExpand)
            .semantics { contentDescription = "展开答案浮窗" }
            .testTag(EDGE_ARROW_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (side == DockSide.Left) AnswerIcons.ChevronRight else AnswerIcons.ChevronLeft,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** `.edge-arrow { border-radius: 0 22px 22px 0 }`. */
private val ARROW_RADIUS = 22.dp
