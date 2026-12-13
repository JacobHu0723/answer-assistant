package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

private val TabItemSpacing = 2.dp
private const val SELECTION_SLIDE_MS = 220

/** One destination shown in [FloatingTabBar]. */
data class TabItem(
    val route: String,
    val label: String,
    /** Outline glyph used while the tab is inactive. */
    val icon: ImageVector,
    /** Solid glyph used while the tab is active; defaults to [icon] when no pair is supplied. */
    val selectedIcon: ImageVector = icon,
)

/**
 * Bottom floating Liquid Glass capsule tab bar: 60dp tall, 30dp radius, 4dp inset, 82x52dp items,
 * 24dp icons and 11sp labels. An inactive tab draws the outline glyph, the active tab the solid
 * one, so selection reads as a weight change on top of the grey pill.
 *
 * The selection is a flat neutral-grey pill that fills the item almost to the bar's edge and
 * glides to the active destination on `graphicsLayer`. It has no gradient, rim or shadow: the
 * reference treats selection as a tone shift, not a raised glass lens, which also avoids the
 * hardware-shadow flicker a translucent elevated surface produced on tab switches.
 *
 * [glassModifier] is appended to the glass surface by the app so it can draw a real backdrop
 * blur (R67) without `:core:designsystem` depending on the blur library.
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
    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }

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
            fill = LocalGlassColors.current.blurFill,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(Tokens.TabBarPadding),
            ) {
                if (selectedIndex >= 0) {
                    TabSelectionPill(
                        selectedIndex = selectedIndex,
                        reducedMotion = reducedMotion,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TabItemSpacing),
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
}

/**
 * Flat grey selection pill. It slides on `graphicsLayer` only, so no draw pass of a translucent
 * surface can flash a dark frame mid-transition.
 */
@Composable
private fun TabSelectionPill(
    selectedIndex: Int,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val layoutDirection = LocalLayoutDirection.current
    val shape = RoundedCornerShape(Tokens.TabBarHighlightRadius)

    val animatedIndex = remember { Animatable(selectedIndex.toFloat()) }
    LaunchedEffect(selectedIndex) {
        val target = selectedIndex.toFloat()
        if (reducedMotion) {
            animatedIndex.snapTo(target)
        } else {
            animatedIndex.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = SELECTION_SLIDE_MS,
                    easing = Tokens.EaseOut,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .size(width = Tokens.TabBarItemWidth, height = Tokens.TabBarItemHeight)
            .graphicsLayer {
                val stepPx = (Tokens.TabBarItemWidth + TabItemSpacing).toPx()
                val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                translationX = direction * animatedIndex.value * stepPx
            }
            .clip(shape)
            .background(colors.tabSelection),
    )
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
            .clip(RoundedCornerShape(Tokens.TabBarHighlightRadius))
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
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier
                .size(Tokens.TabBarIconSize)
                .graphicsLayer {
                    scaleX = selectionScale
                    scaleY = selectionScale
                },
        )
        // A small spacer compensates for the glyph now almost filling its 24dp box: without it the
        // label would sit closer to the icon than the reference's ~5dp optical gap.
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.label,
            color = contentColor,
            style = TextStyle(
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight(600),
                letterSpacing = 0.1.sp,
                // Drop the font's extra ascent/descent padding: it is what pushed the label
                // away from the icon in the first place.
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            maxLines = 1,
        )
    }
}
