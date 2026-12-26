package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion

/** Visual role of a prototype button. */
enum class ButtonTone { Primary, Secondary, Danger }

/** Capsule action with a translucent tint and an optional leading icon. */
@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = Tokens.ButtonHeight,
    radius: Dp = Tokens.ButtonRadius,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    horizontalPadding: Dp = Tokens.ButtonHorizontalPadding,
) {
    val colors = LocalAppColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val tint = when (tone) {
        ButtonTone.Primary -> colors.accentFill
        ButtonTone.Secondary -> null
        ButtonTone.Danger -> colors.red.copy(alpha = 0.12f)
    }
    val contentColor = when (tone) {
        ButtonTone.Primary -> colors.onAccent
        ButtonTone.Secondary -> colors.text
        ButtonTone.Danger -> if (colors.isDark) Color(0xFFFFA8AA) else Color(0xFFAF2434)
    }

    Row(
        modifier = modifier
            .height(height)
            .buttonPress(pressed, enabled)
            .buttonFace(RoundedCornerShape(radius), pressed, enabled, tint)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            // Innermost so the padding is inside the clip, fill and touch target.
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Box(modifier = Modifier.size(8.dp))
        }
        Text(
            text = text,
            color = contentColor,
            fontSize = fontSize,
            fontWeight = FontWeight(620),
            maxLines = 1,
        )
    }
}

/**
 * The prototype's `.icon-btn`: a 40dp round glass button with a 19dp icon. [plain] removes the
 * fill and shadow, leaving only the glyph (used for the detail back/delete actions).
 */
@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    plain: Boolean = false,
    size: Dp = 40.dp,
    iconSize: Dp = 19.dp,
    tint: Color? = null,
) {
    val colors = LocalAppColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(size / 2)

    Box(
        modifier = modifier
            .size(size)
            .buttonPress(pressed, pressedScale = 0.94f)
            .then(if (plain) Modifier.clip(shape) else Modifier.buttonFace(shape, pressed))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: colors.text,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Keep feedback in the draw layer so pressing a button never moves its neighbours. */
@Composable
fun Modifier.buttonPress(
    pressed: Boolean,
    enabled: Boolean = true,
    pressedScale: Float = Tokens.PressedScale,
): Modifier {
    val reduced = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed && !reduced) pressedScale else 1f,
        animationSpec = if (reduced) snap() else tween(Tokens.PressDurationMs, easing = Tokens.EaseOut),
        label = "buttonPress",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else 0.5f
    }
}

/** Section heading above a card group (`15sp/650`). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    Text(
        text = text,
        modifier = modifier.padding(top = 26.dp, bottom = 10.dp),
        color = colors.text,
        fontSize = 15.sp,
        fontWeight = FontWeight(650),
    )
}

/** Page title with a slightly tighter tracking than body text. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    Text(
        text = text,
        modifier = modifier,
        color = colors.text,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight(650),
        letterSpacing = (-0.6).sp,
    )
}

/** Full-width spacer matching the floating tab bar plus its bottom margin. */
@Composable
fun TabBarSpacer(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Tokens.TabBarHeight + Tokens.TabBarBottomMargin),
    )
}
