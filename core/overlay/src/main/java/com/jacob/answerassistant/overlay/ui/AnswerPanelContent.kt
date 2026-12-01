package com.jacob.answerassistant.overlay.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.component.PrimaryButton
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.render.AnswerRenderState
import com.jacob.answerassistant.render.AnswerWebView
import com.jacob.answerassistant.session.SessionState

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
    modifier: Modifier = Modifier,
) {
    val streaming = state is SessionState.Streaming
    val streamingAnswer = (state as? SessionState.Streaming)?.answer
    val answer = when {
        !streamingAnswer.isNullOrEmpty() -> streamingAnswer
        !lastAnswer.isNullOrEmpty() -> lastAnswer
        else -> ""
    }
    val error = state as? SessionState.Error
    val configurationError = error != null && error.sessionId.isEmpty()
    // A capture failure is a local override: it beats stale answers but not a running stream.
    val showCaptureError = localError != null && !streaming
    val errorMessage = when {
        localError != null && !streaming -> localError
        error != null && !configurationError -> error.message
        else -> null
    }
    val dark = androidx.compose.foundation.isSystemInDarkTheme()

    PanelSurface(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            PanelHeader(
                modelName = modelName,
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

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    configurationError -> ConfigurationError(
                        message = error?.message.orEmpty(),
                        onOpenSettings = onOpenSettings,
                    )

                    showCaptureError -> ErrorBody(message = localError.orEmpty())

                    answer.isNotEmpty() -> AnswerWebView(
                        state = AnswerRenderState(markdown = answer, dark = dark),
                        modifier = Modifier.fillMaxSize(),
                    )

                    streaming -> Preparing()
                    error != null -> ErrorBody(message = error.message)
                    else -> EmptyBody()
                }
            }

            if (errorMessage != null) {
                ErrorActions(
                    message = errorMessage,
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
private fun PanelSurface(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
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
    }
}

@Composable
private fun PanelHeader(
    modelName: String,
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
private fun ErrorActions(message: String, onRetry: () -> Unit, onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry, modifier = Modifier.testTag("panel_retry")) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("重试")
        }
        TextButton(onClick = onOpenSettings, modifier = Modifier.testTag("panel_settings")) {
            Text("换模型")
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
