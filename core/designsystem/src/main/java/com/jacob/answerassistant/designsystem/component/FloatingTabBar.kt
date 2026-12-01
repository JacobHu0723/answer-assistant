package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/** One destination shown in [FloatingTabBar]. */
data class TabItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * Bottom floating capsule tab bar. Sits 16dp above the bottom edge, centered, with a 56dp tall
 * glass surface.
 *
 * [collapsed] hides the labels and narrows each item to an icon while the page scrolls (R68).
 * [glassModifier] is appended to the glass surface by the app so it can draw a real backdrop
 * blur (R67) without :core:designsystem depending on the blur library.
 */
@Composable
fun FloatingTabBar(
    items: List<TabItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    collapsed: Boolean = false,
    glassModifier: Modifier = Modifier,
) {
    // Read once for the whole bar: each read registers a system-setting observer (R69).
    val reducedMotion = rememberReducedMotion()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = Tokens.TabBarBottomMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassSurface(
            modifier = Modifier.height(Tokens.TabBarHeight),
            glassModifier = glassModifier,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    TabBarItem(
                        item = item,
                        selected = item.route == selectedRoute,
                        collapsed = collapsed,
                        reducedMotion = reducedMotion,
                        onClick = { onSelect(item.route) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabBarItem(
    item: TabItem,
    selected: Boolean,
    collapsed: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val selectionScale by animateFloatAsState(
        targetValue = if (!reducedMotion && selected) Tokens.SelectedScale else 1f,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = Tokens.SelectionDurationMs, easing = Tokens.EaseOut)
        },
        label = "tabSelectionScale",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) Tokens.PressedScale else 1f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = Tokens.PressDurationMs),
        label = "tabPressScale",
    )
    // R68 / Spec §12.2: this is the single, documented exception to the transform/opacity-only
    // motion rule. The item width may animate because the tab bar is one low-frequency element
    // and the spec mandates a 180ms narrow/expand on scroll.
    val itemWidth by animateDpAsState(
        targetValue = if (collapsed) Tokens.TabBarCollapsedItemWidth else Tokens.TabBarItemWidth,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(durationMillis = Tokens.SelectionDurationMs, easing = Tokens.EaseOut)
        },
        label = "tabItemWidth",
    )
    val highlightColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = Tokens.SelectionDurationMs),
        label = "tabHighlight",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = Tokens.SelectionDurationMs),
        label = "tabContentColor",
    )

    Column(
        modifier = Modifier
            .testTag("tab_${item.route}")
            .width(itemWidth)
            .fillMaxHeight()
            // Press feedback only shrinks, so it never overflows the 56dp pill.
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(Tokens.TabBarHighlightRadius))
            .background(highlightColor)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Scale the icon and label only, so the selected 1.05 scale is not
        // clipped by the capsule's 56dp height.
        Column(
            modifier = Modifier.graphicsLayer {
                scaleX = selectionScale
                scaleY = selectionScale
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = item.icon,
                // Keep accessibility alive when the label is hidden (R68).
                contentDescription = if (collapsed) item.label else null,
                tint = contentColor,
                modifier = Modifier.size(Tokens.TabBarIconSize),
            )
            AnimatedVisibility(
                visible = !collapsed,
                enter = fadeIn(
                    animationSpec = tween(
                        durationMillis = Tokens.SelectionDurationMs,
                        easing = Tokens.EaseOut,
                    ),
                ),
                exit = fadeOut(
                    animationSpec = tween(
                        durationMillis = Tokens.SelectionDurationMs,
                        easing = Tokens.EaseOut,
                    ),
                ),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        color = contentColor,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
