package com.jacob.answerassistant.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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

/**
 * The prototype's `.btn`: 56dp tall, 18dp radius, 16sp/620 label with an optional 20dp icon and
 * `0 22px` horizontal padding (`.btn-sm` narrows both height and padding).
 * Primary uses the accent fill with an accent-tinted shadow, secondary the glass fill with a
 * hairline border, danger the red fill. Press shrinks to 97%.
 */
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
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) 0.97f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(120),
        label = "buttonPressScale",
    )

    val background = when (tone) {
        ButtonTone.Primary -> colors.accentFill
        ButtonTone.Secondary -> colors.card
        ButtonTone.Danger -> colors.red
    }
    val contentColor = when (tone) {
        ButtonTone.Primary -> colors.onAccent
        ButtonTone.Secondary -> colors.text
        ButtonTone.Danger -> Color.White
    }
    val borderColor = if (tone == ButtonTone.Secondary) colors.line else Color.Transparent

    Row(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.5f
            }
            .clip(RoundedCornerShape(radius))
            .background(background)
            .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(radius))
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
 * fill and border, leaving only the glyph (used for the detail back/delete actions).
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
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) 0.94f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(120),
        label = "iconButtonPressScale",
    )
    val background by animateColorAsState(
        targetValue = if (plain) Color.Transparent else colors.card,
        animationSpec = tween(Tokens.SelectionDurationMs),
        label = "iconButtonBackground",
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(size / 2))
            .background(background)
            .then(
                if (plain) {
                    Modifier
                } else {
                    Modifier.border(1.dp, colors.line, RoundedCornerShape(size / 2))
                },
            )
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

/** Page title (`32sp/730/-0.6`). */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val colors = LocalAppColors.current
    Text(
        text = text,
        modifier = modifier,
        color = colors.text,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight(730),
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
