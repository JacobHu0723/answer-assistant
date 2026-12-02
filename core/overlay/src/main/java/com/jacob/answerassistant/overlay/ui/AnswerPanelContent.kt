package com.jacob.answerassistant.overlay.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.component.PrimaryButton
import com.jacob.answerassistant.designsystem.component.ThinkingCard
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.overlay.PanelMotion
import com.jacob.answerassistant.overlay.R
import com.jacob.answerassistant.render.AnswerRenderState
import com.jacob.answerassistant.render.AnswerWebView
import com.jacob.answerassistant.session.RecoveryAction
import com.jacob.answerassistant.session.SessionState
import kotlinx.coroutines.delay

/**
 * Content of the floating answer panel: drag handle, model chip, copy/minimize/close actions,
 * rendered Markdown answer, streaming or error state, and a follow-up input row.
 *
 * [lastAnswer] is the last non-empty streaming snapshot kept by
 * [com.jacob.answerassistant.overlay.OverlayController], so the answer stays visible after the
 * session returns to [SessionState.Idle] (R30). An [SessionState.Error] with a blank session id is
 * a configuration error and only offers settings.
 */
@Composable
fun AnswerPanelContent(
    state: SessionState,
    modelName: String,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    lastAnswer: String? = null,
    localError: String? = null,
    onOpenSettings: () -> Unit = {},
    onInputFocusChanged: (Boolean) -> Unit = {},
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

    PanelSurface(
        modifier = modifier.fillMaxSize(),
        highlightAlpha = { highlight.value },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PanelHeader(
                modelName = modelName,
                contextCompressed = contextCompressed,
                copyEnabled = answer.isNotEmpty(),
                onCopy = onCopy,
                onMinimize = onMinimize,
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
                    .weight(1f),
            ) {
                if (streaming) {
                    ThinkingCard(
                        reasoning = streamingReasoning,
                        // Freeze the elapsed counter once answer text starts (T18 review F5).
                        // Use the live answer here: `answer` falls back to the retained previous
                        // answer, which must not freeze the timer on a same-session follow-up or
                        // regenerate (T18 final review G1).
                        streaming = streaming && streamingAnswer.isNullOrBlank(),
                        // Wait state until the first answer token; once answer text is visible
                        // without reasoning the provider has no thinking channel.
                        showBeforeReasoning = answer.isBlank(),
                        modifier = Modifier.padding(horizontal = 12.dp),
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
                            state = AnswerRenderState(markdown = answer, dark = dark),
                            modifier = Modifier.fillMaxSize(),
                            followOutput = true,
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
                )
            }

            InputBar(
                streaming = streaming,
                enabled = !configurationError,
                onSend = onSend,
                onStop = onStop,
                onFocusChanged = onInputFocusChanged,
            )
        }
    }
}

/** 44dp edge handle shown while the panel is minimized; tapping it restores the panel. */
@Composable
fun MinimizedPanelHandle(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val glass = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) Tokens.PressedScale else 1f,
        animationSpec = tween(durationMillis = Tokens.PressDurationMs),
        label = "panelHandlePressScale",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .shadow(
                elevation = Tokens.GlassShadowElevation,
                shape = CircleShape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(CircleShape)
            .background(glass.fill)
            .border(width = Tokens.GlassBorderWidth, color = glass.edgeHighlight, shape = CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onOpen,
            )
            .testTag("panel_handle"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Lightbulb,
            contentDescription = "打开答案窗",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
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
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(shape)
            .background(glass.fill)
            .border(width = Tokens.GlassBorderWidth, color = glass.edgeHighlight, shape = shape),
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
                    color = MaterialTheme.colorScheme.primary,
                    shape = shape,
                ),
        )
    }
}

@Composable
private fun PanelHeader(
    modelName: String,
    contextCompressed: Boolean,
    copyEnabled: Boolean,
    onCopy: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Drag affordance only; the window intercepts drags over the whole header.
            Box(
                modifier = Modifier
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .semantics { contentDescription = "模型 $modelName" }
                    .testTag("panel_model"),
            ) {
                Text(
                    text = modelName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(
                onClick = onCopy,
                enabled = copyEnabled,
                modifier = Modifier.testTag("panel_copy"),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "复制全文")
            }
            IconButton(
                onClick = onMinimize,
                modifier = Modifier.testTag("panel_minimize"),
            ) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "最小化")
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("panel_close"),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "关闭答案窗")
            }
        }
        if (contextCompressed) {
            // Functional state hint for the truncated request history (Spec §10.6); it lives
            // below the header row so a long model name cannot crowd it out.
            Box(
                modifier = Modifier
                    .padding(start = 12.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag("panel_context_compressed"),
            ) {
                Text(
                    text = stringResource(R.string.panel_context_compressed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun InputBar(
    streaming: Boolean,
    enabled: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    var text by remember { mutableStateOf("") }

    fun submit() {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || streaming) return
        onSend(trimmed)
        text = ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { onFocusChanged(it.isFocused) }
                .testTag("panel_input"),
            enabled = enabled && !streaming,
            placeholder = {
                Text(
                    text = if (streaming) "作答中，可先停止再追问" else "追问…",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            maxLines = 3,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
        )
        if (streaming) {
            FilledIconButton(
                onClick = onStop,
                modifier = Modifier
                    .size(52.dp)
                    .testTag("panel_stop"),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = "停止")
            }
        } else {
            FilledIconButton(
                onClick = { submit() },
                enabled = enabled && text.isNotBlank(),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("panel_send"),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "发送")
            }
        }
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
) {
    Column(
        modifier = Modifier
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
