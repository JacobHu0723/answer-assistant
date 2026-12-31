package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/**
 * The prototype's `.dialog` inside `.scrim`: a 318dp-wide solid card with a 26dp radius that
 * scales in from 94% over 240ms, over a 32% black scrim. Tapping the scrim dismisses.
 *
 * [actions] is the bottom button row; the prototype lays both buttons out at equal width with a
 * 46dp height and a 15dp radius — use [DialogActionButton] for each one.
 */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    headerIcon: ImageVector? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = LocalAppColors.current
    val reducedMotion = rememberReducedMotion()
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(Tokens.DialogEnterDurationMs, easing = Tokens.EaseOut)
        },
        label = "dialogEnter",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // `.scrim.show { animation: fadeIn .2s ease both }` fades the 32% black scrim in
            // alongside the card. It is its own layer so its alpha does not compound with the
            // card's; reduced motion shows it immediately.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress }
                    .background(Color.Black.copy(alpha = 0.32f))
                    // The scrim itself dismisses, matching the prototype's backdrop click.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
            // `.scrim { padding: 28px }`: the card is inset 28dp from the screen edges, so this
            // wrapper shrinks the constraints rather than widening the card.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = modifier
                        .widthIn(max = 318.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = 0.94f + 0.06f * progress
                            scaleY = 0.94f + 0.06f * progress
                            alpha = progress
                        }
                        .raisedSurface(RoundedCornerShape(Tokens.PanelRadius), colors.cardSolid, 14.dp)
                        // Clicks inside the card must not reach the dismiss scrim behind it. This
                        // is a bare pointer consumer rather than `clickable`, so the card's texts
                        // stay separate semantics nodes for accessibility and tests.
                        .pointerInput(Unit) { detectTapGestures { } }
                        .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 16.dp),
                ) {
                    if (headerIcon != null) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                .padding(bottom = 12.dp).size(52.dp)
                                .background(colors.accentSoft, CircleShape).padding(12.dp),
                        )
                    }
                    Text(
                        text = title,
                        modifier = if (headerIcon != null) Modifier.align(Alignment.CenterHorizontally) else Modifier,
                        color = colors.text,
                        fontSize = 20.sp,
                        fontWeight = FontWeight(720),
                    )
                    content()
                    if (actions != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            content = actions,
                        )
                    }
                }
            }
        }
    }
}

/** One button of the dialog action row: equal width, 46dp tall, 23dp radius, 15sp label. */
@Composable
fun RowScope.DialogActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.Secondary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    compactPadding: Boolean = false,
) {
    AppButton(
        text = text,
        onClick = onClick,
        modifier = Modifier.weight(1f).then(modifier),
        tone = tone,
        icon = icon,
        enabled = enabled,
        height = Tokens.DialogButtonHeight,
        radius = Tokens.DialogButtonRadius,
        fontSize = 15.sp,
        horizontalPadding = if (icon != null || compactPadding) 10.dp else Tokens.ButtonHorizontalPadding,
    )
}
