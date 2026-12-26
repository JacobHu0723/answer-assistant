package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/**
 * The prototype's `.segmented`: a chip-colored track with 4dp inset and one selected segment on a
 * solid card fill with a soft shadow. Height 36dp, segment radius 11dp, track radius 14dp.
 */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    tagFor: ((T) -> String)? = null,
) {
    val colors = LocalAppColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .insetSurface(RoundedCornerShape(14.dp), colors.chip)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val active = option == selected
            val shape = RoundedCornerShape(11.dp)
            val contentColor by animateColorAsState(
                targetValue = if (active) colors.text else colors.muted,
                animationSpec = tween(Tokens.SelectionDurationMs),
                label = "segmentContent",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .then(
                        if (active) Modifier.raisedSurface(shape, colors.cardSolid, 2.dp)
                        else Modifier.clip(shape),
                    )
                    .then(if (tagFor != null) Modifier.testTag(tagFor(option)) else Modifier)
                    .clickable(role = Role.RadioButton) { onSelect(option) }
                    .semantics {
                        role = Role.RadioButton
                        toggleableState = if (active) ToggleableState.On else ToggleableState.Off
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    color = contentColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight(600),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * The prototype's `.switch`: a 50x30dp track with a 24dp white thumb that slides 20dp. The track
 * turns green when on. Animated with a 220ms strong ease-out, matching `cubic-bezier(.23,1,.32,1)`.
 */
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.green else colors.chip,
        animationSpec = tween(200),
        label = "switchTrack",
    )
    val reducedMotion = rememberReducedMotion()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 220, easing = Tokens.EaseOut),
        label = "switchThumb",
    )

    Box(
        modifier = modifier
            .size(width = 50.dp, height = 30.dp)
            .insetSurface(CircleShape, trackColor)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) { onCheckedChange(!checked) }
            .semantics { toggleableState = if (checked) ToggleableState.On else ToggleableState.Off },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = 3.dp)
                .size(24.dp)
                .graphicsLayer { translationX = thumbOffset.toPx() * direction }
                .surfaceShadow(CircleShape, 2.dp, Color.Black.copy(alpha = 0.18f))
                .background(Color.White, CircleShape),
        )
    }
}

/**
 * 12dp status dot. The prototype gives it `box-shadow: 0 0 0 6px <chip>`, i.e. a 6dp halo ring
 * that does not affect layout, so the halo is drawn behind instead of padded.
 */
@Composable
fun StatusDot(live: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    val halo = if (live) colors.green.copy(alpha = 0.14f) else colors.chip
    val dot = if (live) colors.green else colors.muted
    Box(
        modifier = modifier
            .size(12.dp)
            .drawBehind {
                val haloRadius = size.minDimension / 2f + 6.dp.toPx()
                drawCircle(color = halo, radius = haloRadius, center = center)
                drawCircle(color = dot, radius = size.minDimension / 2f, center = center)
            },
    )
}
