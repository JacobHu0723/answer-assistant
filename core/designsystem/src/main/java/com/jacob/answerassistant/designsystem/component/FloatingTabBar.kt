package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/** One destination shown in [FloatingTabBar]. */
data class TabItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * Bottom floating capsule tab bar, matching the prototype: 60dp tall, 30dp radius, 6dp inset,
 * 82x48dp items, 21dp icons and 11sp labels. The selected item gets a solid card fill, a soft
 * shadow and a 1.06 icon scale.
 *
 * The bar keeps its size while the page scrolls (the prototype's collapse animation was removed).
 * [glassModifier] is appended to the glass surface by the app so it can draw a real backdrop
 * blur (R67) without :core:designsystem depending on the blur library.
 */
@Composable
fun FloatingTabBar(
    items: List<TabItem>,
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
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
            shape = RoundedCornerShape(Tokens.TabBarShapeRadius),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(Tokens.TabBarPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items.forEach { item ->
                    TabBarItem(
                        item = item,
                        selected = item.route == selectedRoute,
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
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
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
        targetValue = if (!reducedMotion && pressed) 0.95f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = Tokens.PressDurationMs),
        label = "tabPressScale",
    )
    val highlightColor by animateColorAsState(
        targetValue = if (selected) colors.tabActive else Color.Transparent,
        animationSpec = tween(durationMillis = Tokens.SelectionDurationMs),
        label = "tabHighlight",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.text else colors.muted,
        animationSpec = tween(durationMillis = Tokens.SelectionDurationMs),
        label = "tabContentColor",
    )

    Column(
        modifier = Modifier
            .testTag("tab_${item.route}")
            .width(Tokens.TabBarItemWidth)
            .height(Tokens.TabBarItemHeight)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .shadow(
                elevation = if (selected) 4.dp else 0.dp,
                shape = RoundedCornerShape(Tokens.TabBarHighlightRadius),
                clip = false,
                ambientColor = colors.shadowSoft,
                spotColor = colors.shadowSoft,
            )
            .clip(RoundedCornerShape(Tokens.TabBarHighlightRadius))
            .background(highlightColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { this.selected = selected },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .size(Tokens.TabBarIconSize)
                .graphicsLayer {
                    scaleX = selectionScale
                    scaleY = selectionScale
                },
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = item.label,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight(600),
            letterSpacing = 0.1.sp,
            maxLines = 1,
        )
    }
}
