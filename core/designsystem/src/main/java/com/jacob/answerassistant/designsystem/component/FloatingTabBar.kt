package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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

/** One destination shown in [FloatingTabBar]. */
data class TabItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * Bottom floating capsule tab bar. Sits 16dp above the bottom edge, centered,
 * with a 56dp tall glass surface. Scroll-driven collapse is deferred to Task 15.
 */
@Composable
fun FloatingTabBar(
    items: List<TabItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = Tokens.TabBarBottomMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
        GlassSurface(modifier = Modifier.height(Tokens.TabBarHeight)) {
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
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val selectionScale by animateFloatAsState(
        targetValue = if (selected) Tokens.SelectedScale else 1f,
        animationSpec = tween(durationMillis = Tokens.SelectionDurationMs, easing = Tokens.EaseOut),
        label = "tabSelectionScale",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) Tokens.PressedScale else 1f,
        animationSpec = tween(durationMillis = Tokens.PressDurationMs),
        label = "tabPressScale",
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
            .width(Tokens.TabBarItemWidth)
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
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(Tokens.TabBarIconSize),
            )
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
