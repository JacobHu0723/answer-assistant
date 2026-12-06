package com.jacob.answerassistant.overlay.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.component.PrimaryButton
import com.jacob.answerassistant.designsystem.component.ThinkingCard
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.overlay.PanelMotion
import com.jacob.answerassistant.overlay.R
import com.jacob.answerassistant.render.AnswerRenderState
import com.jacob.answerassistant.render.AnswerWebView
import com.jacob.answerassistant.session.RecoveryAction
import com.jacob.answerassistant.session.SessionState
import kotlinx.coroutines.delay

/** Test tag of the panel's hairline thinking box (prototype `.panel .thinking`). */
const val PANEL_THINKING_TAG = "panel_thinking"

/**
 * Content of the floating answer panel, matching the prototype's `.panel`: a grab handle, the
 * model chip with the answer mode, capture/collapse/exit actions, a hairline thinking box, a
 * transparent answer on the glass surface, and a composer row.
 *
 * [lastAnswer] is the last non-empty streaming snapshot kept by
 * [com.jacob.answerassistant.overlay.OverlayController], so the answer stays visible after the
 * session returns to [SessionState.Idle] (R30). An [SessionState.Error] with a blank session id is
 * a configuration error and only offers settings.
 *
 * @param quickMode mirrors the 快速模式 setting next to the model chip (`.overlay-mode`).
 */
@Composable
fun AnswerPanelContent(
    state: SessionState,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onCapture: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    lastAnswer: String? = null,
    localError: String? = null,
    quickMode: Boolean = true,
    /** Asked to flip 快速模式; the controller owns the write-back and the optimistic state. */
    onToggleQuickMode: () -> Unit = {},
    /**
     * Reports the chip's rectangle in window content pixels, or null while it is not composed. The
     * window keeps a press on it out of the header drag band.
     */
    onModeChipBoundsChanged: (Rect?) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onInputFocusChanged: (Boolean) -> Unit = {},
    /** Bumped when a press outside the composer must blur it. */
    clearInputFocusToken: Int = 0,
    /** Reported true while the page holds a non-empty text selection. */
    onSelectionChanged: (Boolean) -> Unit = {},
    /** Bumped when the host releases focus and the page must drop its selection. */
    clearSelectionToken: Int = 0,
    /**
     * Reports the composer's top edge in content pixels, or 0 while it is not laid out. The
     * window routes touches by this measured top instead of guessing the input band, so the
     * error action row above the composer never counts as the input row.
     */
    onComposerTopChanged: (Float) -> Unit = {},
    /**
     * Reports the top edge of the error action row (retry / switch model) in content pixels, or
     * 0 when the row is not shown. The window treats that band as non-focusable (Spec §2).
     */
    onErrorActionsTopChanged: (Float) -> Unit = {},
    dark: Boolean = isSystemInDarkTheme(),
    /**
     * Bumped after a successful capture (Spec §8.1). Each change runs a 180ms accent border
     * flash; it is a color/alpha transition, so it stays under reduced motion (R69).
     */
    flashToken: Int = 0,
    /** Token already flashed by this panel; prevents a restore from replaying it. */
    lastFlashedToken: Int = flashToken,
    onFlashShown: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val streaming = state is SessionState.Streaming
    val contextCompressed =
        (state as? SessionState.Streaming)?.contextCompressed == true
    val streamingAnswer = (state as? SessionState.Streaming)?.answer
    val streamingReasoning = (state as? SessionState.Streaming)?.reasoning.orEmpty()
    val answer = when {
        !streamingAnswer.isNullOrEmpty() -> streamingAnswer
        !lastAnswer.isNullOrEmpty() -> lastAnswer
        else -> ""
    }
    val stateError = state as? SessionState.Error
    // A local capture error overrides everything except a running stream, including a
    // configuration error, so a capture failure is never masked by stale session state.
    val captureError = localError?.takeIf { !streaming }
    val configurationError = stateError != null &&
        stateError.sessionId.isEmpty() &&
        captureError == null
    val genericError = captureError
        ?: stateError?.takeIf { it.sessionId.isNotEmpty() }?.message
    val recoveryActions = when {
        captureError != null -> setOf(RecoveryAction.RETRY, RecoveryAction.SWITCH_MODEL)
        stateError != null && stateError.sessionId.isNotEmpty() -> stateError.actions
        else -> emptySet()
    }

    val highlight = remember { Animatable(0f) }
    LaunchedEffect(flashToken) {
        if (flashToken <= 0 || flashToken == lastFlashedToken) return@LaunchedEffect
        onFlashShown(flashToken)
        if (!ValueAnimator.areAnimatorsEnabled()) {
            // Reduced motion keeps the capture feedback (R69). A tween would snap through both
            // ends within one frame when animators are disabled, so hold the highlight instead.
            highlight.snapTo(1f)
            delay(PanelMotion.CaptureHighlightDurationMs.toLong())
            highlight.snapTo(0f)
        } else {
            highlight.snapTo(0f)
            highlight.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PanelMotion.CaptureHighlightDurationMs / 2,
                    easing = PanelMotion.EaseOut,
                ),
            )
            highlight.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = PanelMotion.CaptureHighlightDurationMs / 2),
            )
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        PanelSurface(
            modifier = Modifier.fillMaxSize(),
            highlightAlpha = { highlight.value },
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                PanelHeader(
                    quickMode = quickMode,
                    onToggleQuickMode = onToggleQuickMode,
                    onModeChipBoundsChanged = onModeChipBoundsChanged,
                    contextCompressed = contextCompressed,
                    onCapture = onCapture,
                    onClose = onClose,
                )
                if (streaming) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
                ) {
                    if (streaming) {
                        ThinkingBox(
                            reasoning = streamingReasoning,
                            // Freeze the elapsed counter once answer text starts (T18 review F5).
                            // Use the live answer here: `answer` falls back to the retained
                            // previous answer, which must not freeze the timer on a same-session
                            // follow-up or regenerate (T18 final review G1).
                            streaming = streaming && streamingAnswer.isNullOrBlank(),
                            // Wait state until the first answer token; once answer text is
                            // visible without reasoning the provider has no thinking channel.
                            showBeforeReasoning = answer.isBlank(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        when {
                            captureError != null -> ErrorBody(message = captureError)

                            configurationError -> ConfigurationError(
                                message = stateError?.message.orEmpty(),
                                onOpenSettings = onOpenSettings,
                            )

                            answer.isNotEmpty() -> AnswerWebView(
                                // Transparent so the glass panel shows through; the panel keeps
                                // its own base typography (`.panel .answer-card`).
                                state = AnswerRenderState(
                                    markdown = answer,
                                    dark = dark,
                                    transparent = true,
                                ),
                                modifier = Modifier.fillMaxSize(),
                                followOutput = true,
                                onSelectionChanged = onSelectionChanged,
                                clearSelectionToken = clearSelectionToken,
                            )

                            streaming -> Preparing()
                            genericError != null -> ErrorBody(message = genericError)
                            else -> EmptyBody()
                        }
                    }
                }

                if (genericError != null) {
                    ErrorActions(
                        message = genericError.takeIf { answer.isNotEmpty() },
                        actions = recoveryActions,
                        onRetry = onRetry,
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            onErrorActionsTopChanged(coordinates.positionInWindow().y)
                        },
                    )
                }

                // A row that leaves the composition fires no layout callback, so clear its band
                // explicitly; otherwise the space above the composer stays non-focusable.
                LaunchedEffect(genericError != null) {
                    if (genericError == null) onErrorActionsTopChanged(0f)
                }

                InputBar(
                    streaming = streaming,
                    enabled = !configurationError,
                    onSend = onSend,
                    onStop = onStop,
                    onFocusChanged = onInputFocusChanged,
                    clearFocusToken = clearInputFocusToken,
                    modifier = Modifier.onGloballyPositioned { coordinates ->
                        onComposerTopChanged(coordinates.positionInWindow().y)
                    },
                )
            }
        }
    }
}

/**
 * The prototype's `.panel .thinking`: a hairline bordered box with no fill or shadow, sitting in
 * the panel body above the answer.
 */
@Composable
private fun ThinkingBox(
    reasoning: String,
    streaming: Boolean,
    showBeforeReasoning: Boolean,
) {
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(shape)
            .border(width = 1.dp, color = colors.line, shape = shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(PANEL_THINKING_TAG),
    ) {
        ThinkingCard(
            reasoning = reasoning,
            streaming = streaming,
            showBeforeReasoning = showBeforeReasoning,
        )
    }
}

@Composable
private fun PanelSurface(
    modifier: Modifier = Modifier,
    highlightAlpha: () -> Float = { 0f },
    content: @Composable () -> Unit,
) {
    val glass = LocalGlassColors.current
    val colors = LocalAppColors.current
    val shape = RoundedCornerShape(Tokens.PanelRadius)
    Box(
        modifier = modifier
            .shadow(
                elevation = PANEL_SHADOW_ELEVATION,
                shape = shape,
                clip = false,
                ambientColor = colors.shadow,
                spotColor = colors.shadow,
            )
            .clip(shape)
            // The panel is its own overlay window, so nothing can be blurred behind it; an
            // opaque fill is the prototype's glass resolved against the app's own background.
            .background(glass.opaqueFill)
            .border(width = 1.dp, color = colors.line, shape = shape),
    ) {
        content()
        // Capture-success edge highlight. `graphicsLayer` alpha reads the animation state in the
        // draw phase, so the flash never triggers layout or recomposition of the panel content.
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = highlightAlpha() }
                .border(
                    width = 2.dp,
                    color = colors.accent,
                    shape = shape,
                ),
        )
    }
}

@Composable
private fun PanelHeader(
    quickMode: Boolean,
    onToggleQuickMode: () -> Unit,
    onModeChipBoundsChanged: (Rect?) -> Unit,
    contextCompressed: Boolean,
    onCapture: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = LocalAppColors.current
    DisposableEffect(Unit) { onDispose { onModeChipBoundsChanged(null) } }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
    ) {
        // `.panel-grab`: 34x4dp, muted at 35%, centred, 9dp above the model row.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Drag affordance only; the window intercepts drags over the whole header.
            Box(
                modifier = Modifier
                    .size(width = 34.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.muted.copy(alpha = 0.35f)),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // `.overlay-mode`: the 快速模式 switch, mirroring the settings row both ways.
            val chipInteraction = remember { MutableInteractionSource() }
            val chipPressed by chipInteraction.collectIsPressedAsState()
            val chipScale by animateFloatAsState(
                targetValue = if (chipPressed) 0.94f else 1f,
                animationSpec = tween(durationMillis = PRESS_MS),
                label = "modeChipPressScale",
            )
            // The label names the action, not the state, like the prototype's aria-label:
            // "快速模式" plus ToggleableState.Off would otherwise read as "快速模式, 关闭".
            val chipLabel = stringResource(
                if (quickMode) {
                    R.string.panel_mode_switch_to_thinking
                } else {
                    R.string.panel_mode_switch_to_quick
                },
            )
            Box(
                modifier = Modifier
                    .onGloballyPositioned { onModeChipBoundsChanged(it.boundsInWindow()) }
                    .graphicsLayer {
                        scaleX = chipScale
                        scaleY = chipScale
                    }
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.accentSoft)
                    .toggleable(
                        value = !quickMode,
                        interactionSource = chipInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onValueChange = { onToggleQuickMode() },
                    )
                    .semantics { contentDescription = chipLabel }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("panel_mode"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (quickMode) R.string.panel_mode_quick else R.string.panel_mode_thinking,
                    ),
                    color = colors.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight(600),
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            HeaderIconButton(
                icon = AnswerIcons.Capture,
                contentDescription = "截屏识题",
                tag = "panel_capture",
                onClick = onCapture,
            )
            HeaderIconButton(
                icon = AnswerIcons.Exit,
                contentDescription = "退出识屏",
                tag = "panel_close",
                onClick = onClose,
            )
        }
        if (contextCompressed) {
            // Functional state hint for the truncated request history (Spec §10.6).
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.accentSoft)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag("panel_context_compressed"),
            ) {
                Text(
                    text = stringResource(R.string.panel_context_compressed),
                    color = colors.accent,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

/** `.panel-actions .icon-btn`: a 34dp transparent square with an 18dp muted stroke glyph. */
@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = PRESS_MS),
        label = "headerIconPressScale",
    )

    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(17.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun InputBar(
    streaming: Boolean,
    enabled: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    clearFocusToken: Int,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var text by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(clearFocusToken) {
        if (clearFocusToken > 0) focusManager.clearFocus()
    }

    fun submit() {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || streaming) return
        onSend(trimmed)
        text = ""
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = colors.line)
            .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // `.input`: 44dp tall, r22, hairline border, `--card` fill, 15dp side padding.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.card)
                    .border(width = 1.dp, color = colors.line, shape = RoundedCornerShape(22.dp))
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    enabled = enabled && !streaming,
                    singleLine = true,
                    textStyle = LocalTextStyle.current.copy(
                        color = colors.text,
                        fontSize = 14.sp,
                    ),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                        .testTag("panel_input"),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) {
                                Text(
                                    text = stringResource(
                                        if (streaming) {
                                            R.string.panel_input_streaming
                                        } else {
                                            R.string.panel_input_hint
                                        },
                                    ),
                                    color = colors.muted,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
            }
            RoundActionButton(
                icon = if (streaming) AnswerIcons.Stop else AnswerIcons.Send,
                contentDescription = stringResource(
                    if (streaming) R.string.panel_stop else R.string.panel_send,
                ),
                tag = if (streaming) "panel_stop" else "panel_send",
                enabled = if (streaming) true else enabled && text.isNotBlank(),
                onClick = if (streaming) onStop else ({ submit() }),
            )
        }
    }
}

/** `.panel-composer .round`: a 44dp accent circle with a 19dp glyph. */
@Composable
private fun RoundActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = PRESS_MS),
        label = "roundActionPressScale",
    )

    Box(
        modifier = Modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.5f
            }
            .shadow(
                elevation = 6.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = colors.accent.copy(alpha = 0.4f),
                spotColor = colors.accent.copy(alpha = 0.4f),
            )
            .clip(CircleShape)
            .background(colors.accentFill)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            )
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.onAccent,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun ConfigurationError(message: String, onOpenSettings: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = Icons.Filled.Settings,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Text(
            text = message.ifEmpty { "未配置模型或 API Key" },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "请在设置中完成模型与 Key 配置后重试",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PrimaryButton(
            text = "打开设置",
            onClick = onOpenSettings,
            modifier = Modifier.testTag("panel_settings"),
        )
    }
}

@Composable
private fun ErrorActions(
    message: String?,
    actions: Set<RecoveryAction>,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        // Only shown when the answer body is present; an empty body already renders the message.
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            if (RecoveryAction.RETRY in actions) {
                TextButton(onClick = onRetry, modifier = Modifier.testTag("panel_retry")) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("重试")
                }
            }
            when {
                RecoveryAction.REENTER_KEY in actions -> TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("panel_settings"),
                ) {
                    Text("重新填写")
                }

                RecoveryAction.SWITCH_MODEL in actions -> TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("panel_settings"),
                ) {
                    Text("切换模型")
                }
            }
        }
    }
}

@Composable
private fun Preparing() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "正在解答…",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ErrorBody(message: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(24.dp),
        )
    }
}

@Composable
private fun EmptyBody() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "暂无答案",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** `.panel` shadow is `0 26px 60px rgba(0,0,0,.22)`, stronger than the ordinary glass card. */
private val PANEL_SHADOW_ELEVATION = 26.dp

/** `.icon-btn:active { transform: scale(.94) }` / `.round:active` with `transition .12s`. */
private const val PRESS_MS = 120

/** `.drag-hint` transition is `opacity .2s, transform .2s`. */
private const val HINT_FADE_MS = 200
