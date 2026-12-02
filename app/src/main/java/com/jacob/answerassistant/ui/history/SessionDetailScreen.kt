package com.jacob.answerassistant.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme
import coil.compose.AsyncImage
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.designsystem.component.ThinkingCard
import com.jacob.answerassistant.render.AnswerRenderState
import com.jacob.answerassistant.render.AnswerWebView
import com.jacob.answerassistant.session.RecoveryAction
import com.jacob.answerassistant.session.SessionState
import java.io.File

/** Test tags used by the detail screen. */
const val DETAIL_COPY_TAG = "detail_copy"
const val DETAIL_INPUT_TAG = "detail_input"
const val DETAIL_SEND_TAG = "detail_send"
const val DETAIL_STOP_TAG = "detail_stop"
const val DETAIL_REGENERATE_TAG = "detail_regenerate"
const val DETAIL_BUSY_TAG = "detail_busy"
const val DETAIL_ERROR_RETRY_TAG = "detail_error_retry"
const val DETAIL_ERROR_SETTINGS_TAG = "detail_error_settings"
const val DETAIL_DELETE_TAG = "detail_delete"
const val DETAIL_DELETE_DIALOG_TAG = "detail_delete_dialog"
const val DETAIL_DELETE_CONFIRM_TAG = "detail_delete_confirm"
const val DETAIL_DELETE_CANCEL_TAG = "detail_delete_cancel"
const val DETAIL_IMAGE_MISSING_TAG = "detail_image_missing"

/**
 * Session detail (R47): a collapsible original screenshot, a header copy-all action, the
 * message list (user bubbles, rendered answers, collapsed thinking), and a bottom input with
 * send, stop and regenerate. Stateless so instrumented tests can render it with sample data.
 */
@Composable
fun SessionDetailScreen(
    session: SessionEntity?,
    messages: List<MessageEntity>,
    state: SessionState,
    isLoaded: Boolean,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
    actionRejected: Boolean = false,
) {
    val sessionId = session?.id
    val streamingState = state as? SessionState.Streaming
    val streaming = streamingState != null && streamingState.sessionId == sessionId
    // Only this session's errors belong here; capture failures carry an empty id and are shown
    // by the overlay instead of every detail screen (R47).
    val streamError = (state as? SessionState.Error)
        ?.takeIf { it.sessionId == sessionId }
    val lastMessageIsAssistant = messages.lastOrNull()?.role == ROLE_ASSISTANT
    val questionPrefix = stringResource(R.string.detail_copy_question_prefix)

    Column(modifier = modifier.fillMaxSize()) {
        DetailHeader(
            title = session?.title.orEmpty().ifBlank { stringResource(R.string.detail_title_placeholder) },
            copyText = remember(messages, questionPrefix) {
                buildCopyText(messages, questionPrefix)
            },
            canDelete = session != null,
            onBack = onBack,
            onDelete = onDelete,
        )

        if (!isLoaded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else if (session == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.detail_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            CollapsibleImage(session = session)

            if (streaming) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                )
            }

            if (messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.detail_empty_messages),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                        if (message.role == ROLE_USER) {
                            UserBubble(text = message.content)
                        } else {
                            val isLast = index == messages.lastIndex
                            val streamed = isLast && streaming
                            AssistantAnswer(
                                content = if (streamed) streamingState?.answer.orEmpty() else message.content,
                                reasoning = if (streamed) {
                                    streamingState?.reasoning.orEmpty()
                                } else {
                                    message.reasoning.orEmpty()
                                },
                                streaming = streamed,
                                dark = darkTheme,
                                stopped = !streamed && message.status == STATUS_STOPPED,
                            )
                        }
                    }
                }
            }

            if (streamError != null) {
                // 重试 regenerates the last assistant answer; a setup failure with no
                // assistant message to replace offers the message and settings only (T18
                // review F4).
                StreamErrorActions(
                    message = streamError.message,
                    actions = if (lastMessageIsAssistant) {
                        streamError.actions
                    } else {
                        streamError.actions - RecoveryAction.RETRY
                    },
                    onRetry = onRegenerate,
                    onOpenSettings = onOpenSettings,
                )
            }
        }

        // Always present so the first store emission does not flash the input away.
        if (actionRejected) {
            Text(
                text = stringResource(R.string.detail_other_stream_busy),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag(DETAIL_BUSY_TAG),
            )
        }

        DetailInputBar(
            streaming = streaming,
            enabled = isLoaded,
            canRegenerate = !streaming && lastMessageIsAssistant,
            onSend = onSend,
            onStop = onStop,
            onRegenerate = onRegenerate,
        )
    }
}

@Composable
private fun DetailHeader(
    title: String,
    copyText: String,
    canDelete: Boolean,
    onBack: () -> Unit,
    onDelete: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.detail_back),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = { showDeleteConfirm = true },
            enabled = canDelete,
            modifier = Modifier.testTag(DETAIL_DELETE_TAG),
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = stringResource(R.string.detail_delete),
            )
        }
        IconButton(
            onClick = { clipboard.setText(AnnotatedString(copyText)) },
            enabled = copyText.isNotBlank(),
            modifier = Modifier.testTag(DETAIL_COPY_TAG),
        ) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.detail_copy),
            )
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            modifier = Modifier.testTag(DETAIL_DELETE_DIALOG_TAG),
            title = { Text(stringResource(R.string.detail_delete_title)) },
            text = { Text(stringResource(R.string.detail_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    modifier = Modifier.testTag(DETAIL_DELETE_CONFIRM_TAG),
                ) {
                    Text(
                        text = stringResource(R.string.detail_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.testTag(DETAIL_DELETE_CANCEL_TAG),
                ) {
                    Text(stringResource(R.string.detail_delete_cancel))
                }
            },
        )
    }
}

@Composable
private fun CollapsibleImage(session: SessionEntity) {
    // Cleanup, restore or a manual deletion can remove the screenshot; show a compact row
    // instead of an expand control that would reveal an empty placeholder (M6).
    val imageExists = remember(session.imagePath) {
        originalImageExists(session.imagePath) { File(it).exists() }
    }
    if (!imageExists) {
        Text(
            text = stringResource(R.string.detail_image_missing),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag(DETAIL_IMAGE_MISSING_TAG),
        )
        return
    }

    var expanded by rememberSaveable(session.id) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.padding(start = 8.dp),
        ) {
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = stringResource(
                    if (expanded) R.string.detail_hide_image else R.string.detail_show_image,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (expanded) {
            AsyncImage(
                model = remember(session.imagePath) { File(session.imagePath) },
                contentDescription = stringResource(R.string.detail_original_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(0.85f),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun AssistantAnswer(
    content: String,
    reasoning: String,
    streaming: Boolean,
    dark: Boolean,
    stopped: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ThinkingCard(
            reasoning = reasoning,
            // Freeze the elapsed counter once answer text starts: the thinking phase is over
            // even though the stream continues (T18 review F5).
            streaming = streaming && content.isBlank(),
            showBeforeReasoning = content.isBlank(),
        )
        when {
            content.isNotBlank() -> {
                // Single source of truth for the rendered size. Deliberately not keyed on
                // content: streaming grows the answer and every report replaces the value.
                var measuredPx by remember { mutableIntStateOf(0) }
                // Android WebView maps CSS px to density-independent pixels for this page
                // (devicePixelRatio == Compose density with width=device-width/initial-scale=1),
                // so the reported height is already dp; dividing by density would shrink it.
                val answerHeight = if (measuredPx > 0) {
                    measuredPx.dp
                } else {
                    estimatedAnswerHeight(content)
                }
                AnswerWebView(
                    state = AnswerRenderState(markdown = content, dark = dark),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(answerHeight),
                    onContentHeight = { measuredPx = it },
                )
            }

            streaming -> Text(
                text = stringResource(R.string.detail_streaming),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            else -> Unit
        }
        // Stopping during the thinking phase leaves no answer text, but the row is still
        // stopped and must be labelled (Spec §10.5). `stopped` is never true for done/error
        // or the streaming row itself.
        if (stopped) {
            Text(
                text = stringResource(R.string.detail_stopped),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun StreamErrorActions(
    message: String,
    actions: Set<RecoveryAction>,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            if (RecoveryAction.RETRY in actions) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.testTag(DETAIL_ERROR_RETRY_TAG),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.detail_error_retry))
                }
            }
            when {
                RecoveryAction.REENTER_KEY in actions -> TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag(DETAIL_ERROR_SETTINGS_TAG),
                ) {
                    Text(stringResource(R.string.detail_error_reenter_key))
                }

                RecoveryAction.SWITCH_MODEL in actions -> TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag(DETAIL_ERROR_SETTINGS_TAG),
                ) {
                    Text(stringResource(R.string.detail_error_switch_model))
                }
            }
        }
    }
}

@Composable
private fun DetailInputBar(
    streaming: Boolean,
    enabled: Boolean,
    canRegenerate: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onRegenerate: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }

    fun submit() {
        if (!enabled) return
        val trimmed = text.trim()
        if (trimmed.isEmpty() || streaming) return
        onSend(trimmed)
        text = ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(
            onClick = onRegenerate,
            enabled = enabled && canRegenerate,
            modifier = Modifier.testTag(DETAIL_REGENERATE_TAG),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(R.string.detail_regenerate),
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .weight(1f)
                .testTag(DETAIL_INPUT_TAG),
            enabled = enabled && !streaming,
            placeholder = {
                Text(
                    text = stringResource(R.string.detail_input_hint),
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
                    .testTag(DETAIL_STOP_TAG),
            ) {
                Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = stringResource(R.string.detail_stop),
                )
            }
        } else {
            FilledIconButton(
                onClick = { submit() },
                enabled = enabled && text.isNotBlank(),
                modifier = Modifier
                    .size(52.dp)
                    .testTag(DETAIL_SEND_TAG),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.detail_send),
                )
            }
        }
    }
}

/**
 * Pre-measure fallback for one answer, used only until the renderer reports its first measured
 * height; after that the item is sized to the rendered content.
 */
private fun estimatedAnswerHeight(markdown: String): Dp {
    val lines = markdown.length / 18 + markdown.count { it == '\n' } + 3
    return (lines * 24).coerceIn(160, 560).dp
}

/** Copy-all text: user questions labelled, assistant answers kept as Markdown. */
private fun buildCopyText(messages: List<MessageEntity>, questionPrefix: String): String = messages
    .filter { it.content.isNotBlank() }
    .joinToString("\n\n") { message ->
        if (message.role == ROLE_USER) "$questionPrefix${message.content}" else message.content
    }
    .trim()

/**
 * Pure check behind the detail screen's original-image row: a blank path or a predicate that
 * rejects it means the screenshot is gone (M6).
 */
internal fun originalImageExists(path: String, exists: (String) -> Boolean): Boolean =
    path.isNotBlank() && exists(path)

private const val ROLE_USER = "user"
private const val ROLE_ASSISTANT = "assistant"
private const val STATUS_STOPPED = "stopped"
