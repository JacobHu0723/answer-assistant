package com.jacob.answerassistant.designsystem.component

import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors

/** One diffuse shadow outside the silhouette. A second, tight shadow makes glass look solid. */
fun Modifier.surfaceShadow(shape: Shape, elevation: Dp, color: Color): Modifier {
    if (elevation <= 0.dp) return this
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply { addOutline(outline) }
        val height = elevation.toPx()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            // Keep antialiased pixels at the cutout from drawing a black fringe.
            this.color = color.toArgb()
            setShadowLayer(height * 2.2f, 0f, height * 0.72f, color.toArgb())
        }
        onDrawBehind {
            // Leave the interior clear so the backdrop can pass through the translucent tint.
            clipPath(path, ClipOp.Difference) {
                drawIntoCanvas { it.nativeCanvas.drawPath(path.asAndroidPath(), paint) }
            }
        }
    }
}

/** Translucency and a diffuse shadow separate surfaces without outlining each nested layer. */
@Composable
fun Modifier.raisedSurface(
    shape: Shape,
    fill: Color = LocalAppColors.current.card,
    elevation: Dp = 7.dp,
    glassModifier: Modifier = Modifier,
): Modifier {
    return surfaceShadow(shape, elevation, LocalAppColors.current.shadow)
        .clip(shape)
        .background(fill)
        .then(glassModifier)
}

/** A solid tint keeps the action legible across the full width of its capsule. */
@Composable
fun Modifier.buttonFace(
    shape: Shape,
    pressed: Boolean,
    enabled: Boolean = true,
    tint: Color? = null,
    elevation: Dp = if (tint == null) 4.dp else 6.dp,
): Modifier {
    val colors = LocalAppColors.current
    val lift = if (pressed || !enabled) 0.dp else elevation
    val neutral = if (colors.isDark) Color.White.copy(alpha = 0.10f) else colors.card
    val face = raisedSurface(shape, tint ?: neutral, lift)
    return if (pressed && enabled) face.background(colors.chip) else face
}

/** Keep fields quiet. A focused input still gets the full accent outline. */
@Composable
fun Modifier.insetSurface(
    shape: Shape,
    fill: Color = LocalAppColors.current.card,
    focused: Boolean = false,
): Modifier {
    val field = clip(shape).background(fill)
    return if (focused) field.border(1.dp, LocalAppColors.current.accent, shape) else field
}
