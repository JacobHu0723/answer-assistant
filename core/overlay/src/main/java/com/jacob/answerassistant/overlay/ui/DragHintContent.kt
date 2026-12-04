package com.jacob.answerassistant.overlay.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.overlay.R
import kotlin.math.sqrt

/** Test tag of the one-shot drag hint bubble. */
const val PANEL_DRAG_HINT_TAG = "panel_drag_hint"

/** Test tag of the bubble alone, excluding the tail (`.drag-hint`). */
const val DRAG_HINT_BUBBLE_TAG = "panel_drag_hint_bubble"

/** Test tag of the downward tail (`.drag-hint::after`). */
const val DRAG_HINT_TAIL_TAG = "panel_drag_hint_tail"

/** `.drag-hint` transition is `opacity .2s, transform .2s`. */
private const val HINT_FADE_MS = 200

/** `.drag-hint { border-radius: 14px; padding: 9px 13px }`. */
private val HintShape = RoundedCornerShape(14.dp)

/**
 * Half of the rotated square's diagonal, `6√2 ≈ 8.49dp`: how far the diamond reaches past the
 * bubble's bottom edge. The tail's canvas is a full diagonal wide and tall so the rotated corners
 * fit inside a plain layout box, which keeps the shape measurable instead of relying on a
 * `graphicsLayer` rotation whose bounds are transform-dependent.
 */
private val TailProtrusion = 8.5.dp

private val TailBox = TailProtrusion * 2

/**
 * The one-shot 按住顶部拖动 hint (`.drag-hint`): a bubble with a downward tail, drawn above the
 * panel's grab handle. It lives in its own non-touchable window because the prototype places it
 * outside the panel's box (`top: 74px` against the panel's `top: 120px`).
 */
@Composable
fun DragHintContent(visible: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    val glass = LocalGlassColors.current
    val reducedMotion = rememberReducedMotion()

    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) {
            fadeIn(snap())
        } else {
            // `.drag-hint` rises 6px as it fades in: `translateY(6px)` -> `translateY(0)`.
            fadeIn(tween(HINT_FADE_MS, easing = Tokens.EaseOut)) + slideInVertically(
                animationSpec = tween(HINT_FADE_MS, easing = Tokens.EaseOut),
                initialOffsetY = { it / 8 },
            )
        },
        exit = fadeOut(tween(HINT_FADE_MS)),
        modifier = modifier.testTag(PANEL_DRAG_HINT_TAG),
    ) {
        // The bottom padding is exactly the tail's visible reach, so the box the window measures
        // ends at the tip and `dragHintRect` can drop it straight onto the panel's top edge.
        Box(modifier = Modifier.padding(bottom = TailProtrusion)) {
            Box(
                modifier = Modifier
                    .testTag(DRAG_HINT_BUBBLE_TAG)
                    // `.drag-hint { box-shadow: var(--shadow) }`: 0 12px 34px of the theme's
                    // shadow colour, the same soft lift every floating surface carries.
                    .shadow(
                        elevation = 12.dp,
                        shape = HintShape,
                        clip = false,
                        ambientColor = colors.shadow,
                        spotColor = colors.shadow,
                    )
                    .clip(HintShape)
                    // The bubble is its own overlay window, so nothing can be blurred behind it.
                    // It uses the same opaque material as the panel and pill (#FFF5F6) instead of
                    // the translucent glass tint, which let the page underneath show through.
                    .background(glass.opaqueFill)
                    .border(width = 1.dp, color = colors.line, shape = HintShape)
                    .padding(horizontal = 13.dp, vertical = 9.dp),
            ) {
                Text(
                    text = stringResource(R.string.panel_drag_hint),
                    color = colors.text,
                    fontSize = 13.sp,
                    lineHeight = 19.5.sp,
                    fontWeight = FontWeight(500),
                    maxLines = 1,
                )
            }
            // Downward tail (`.drag-hint::after`): a 12dp square rotated 45° whose centre sits on
            // the bubble's bottom edge, so only its lower half shows as a ~6dp diamond. Its upper
            // half paints over the bubble's bottom hairline, exactly as the pseudo-element does,
            // which is what makes the neck read as continuous.
            Canvas(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    // Half the canvas sits above the bubble's bottom edge and half below it, so
                    // its centre — the diamond's centre — lands exactly on that edge.
                    .offset(y = TailProtrusion)
                    .size(TailBox)
                    .testTag(DRAG_HINT_TAIL_TAG),
            ) {
                val half = size.minDimension / 2f
                val diamond = Path().apply {
                    moveTo(half, 0f)
                    lineTo(size.width, half)
                    lineTo(half, size.height)
                    lineTo(0f, half)
                    close()
                }
                drawPath(diamond, color = glass.opaqueFill)

                // Only the right and bottom hairlines exist on the pseudo-element. After the 45°
                // rotation they become the diamond's two lower sides; the upper two would cross
                // the bubble's face.
                val stroke = 1.dp.toPx()
                drawLine(
                    color = colors.line,
                    start = Offset(0f, half),
                    end = Offset(half, size.height),
                    strokeWidth = stroke,
                )
                drawLine(
                    color = colors.line,
                    start = Offset(half, size.height),
                    end = Offset(size.width, half),
                    strokeWidth = stroke,
                )
            }
        }
    }
}
