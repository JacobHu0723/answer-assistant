package com.jacob.answerassistant.ui.history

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.isSystemInDarkTheme
import coil.compose.AsyncImage
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.AppDialog
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.CircleIconButton
import com.jacob.answerassistant.designsystem.component.DialogActionButton
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.component.ScreenEnter
import com.jacob.answerassistant.designsystem.component.ThinkingCard
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.render.AnswerRenderState
import com.jacob.answerassistant.render.AnswerWebView
import com.jacob.answerassistant.session.RecoveryAction
import com.jacob.answerassistant.session.SessionState
import java.io.File
import java.time.ZoneId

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
const val DETAIL_IMAGE_TAG = "detail_image"
const val DETAIL_IMAGE_ZOOM_TAG = "detail_image_zoom"
const val DETAIL_IMAGE_PREVIEW_TAG = "detail_image_preview"
const val DETAIL_META_TAG = "detail_meta"

/**
 * Session detail, ported from the prototype's `#screen-detail`: a round back button with a 17sp
 * 「解答详情」 title and a plain delete action, the meta row (timestamp · model chip · turn count),
 * a 156dp screenshot card with a zoom control, the folded thinking card, and the answer card
 * whose hairline footer carries 复制全文 / 重新生成. A gradient composer pinned to the bottom
 * holds the follow-up input.
 *
 * Stateless so instrumented tests can render it with sample data.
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
    val streamError = (state as? SessionState.Error)?.takeIf { it.sessionId == sessionId }
    val lastMessageIsAssistant = messages.lastOrNull()?.role == ROLE_ASSISTANT
    val questionPrefix = stringResource(R.string.detail_copy_question_prefix)
    val copyText = remember(messages, questionPrefix) {
        buildCopyText(messages, questionPrefix)
    }
    val clipboard = LocalClipboardManager.current
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    if (showDeleteConfirm) {
        DeleteSessionDialog(
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            },
        )
    }

    ScreenEnter(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The app shell leaves IME insets to the screen (no windowSoftInputMode), so the
                // composer must lift itself above the keyboard.
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Tokens.PageHorizontalPadding)
                    // 96dp clears the floating composer (prototype `padding-bottom:96px`); the
                    // gesture bar's inset is added because this route runs under the system bar.
                    .padding(
                        top = 8.dp,
                        bottom = 96.dp + WindowInsets.navigationBars
                            .asPaddingValues()
                            .calculateBottomPadding(),
                    ),
            ) {
                DetailTopBar(
                    title = stringResource(R.string.detail_title_placeholder),
                    canDelete = session != null,
                    onBack = onBack,
                    onDelete = { showDeleteConfirm = true },
                )

                when {
                    !isLoaded -> CenteredState { CircularProgressIndicator() }

                    session == null -> CenteredState {
                        Text(
                            text = stringResource(R.string.detail_not_found),
                            color = LocalAppColors.current.muted,
                            fontSize = 15.sp,
                        )
                    }

                    messages.isEmpty() -> CenteredState {
                        Text(
                            text = stringResource(R.string.detail_empty_messages),
                            color = LocalAppColors.current.muted,
                            fontSize = 15.sp,
                        )
                    }

                    else -> DetailContent(
                        session = session,
                        messages = messages,
                        streaming = streaming,
                        streamingState = streamingState,
                        streamError = streamError,
                        lastMessageIsAssistant = lastMessageIsAssistant,
                        darkTheme = darkTheme,
                        onCopy = { clipboard.setText(AnnotatedString(copyText)) },
                        onRegenerate = onRegenerate,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }

            DetailComposer(
                streaming = streaming,
                enabled = isLoaded,
                actionRejected = actionRejected,
                onSend = onSend,
                onStop = onStop,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun DetailTopBar(
    title: String,
    canDelete: Boolean,
    onBack: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircleIconButton(
            icon = AnswerIcons.ChevronLeft,
            contentDescription = stringResource(R.string.detail_back),
            onClick = onBack,
        )
        Text(
            text = title,
            color = colors.text,
            fontSize = 17.sp,
            fontWeight = FontWeight(680),
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .padding(start = 2.dp),
        )
        if (canDelete) {
            CircleIconButton(
                icon = AnswerIcons.Trash,
                contentDescription = stringResource(R.string.detail_delete),
                onClick = onDelete,
                modifier = Modifier.testTag(DETAIL_DELETE_TAG),
                plain = true,
            )
        }
    }
}

@Composable
private fun CenteredState(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun DetailContent(
    session: SessionEntity,
    messages: List<MessageEntity>,
    streaming: Boolean,
    streamingState: SessionState.Streaming?,
    streamError: SessionState.Error?,
    lastMessageIsAssistant: Boolean,
    darkTheme: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        DetailMetaRow(session = session, messages = messages)
        OriginalImageCard(
            session = session,
            question = detailQuestionText(session, messages),
            dark = darkTheme,
        )
        Spacer(Modifier.height(12.dp))

        // The capture flow seeds the conversation with a synthetic question; the prototype's
        // detail page shows the screenshot instead, so that row stays out of the layout.
        val visible = detailVisibleMessages(messages)
        visible.forEachIndexed { index, message ->
            val isLast = index == visible.lastIndex
            val streamed = isLast && streaming
            if (message.role == ROLE_USER) {
                UserBubble(text = message.content)
                Spacer(Modifier.height(10.dp))
                return@forEachIndexed
            }

            val content = if (streamed) streamingState?.answer.orEmpty() else message.content
            val reasoning = if (streamed) {
                streamingState?.reasoning.orEmpty()
            } else {
                message.reasoning.orEmpty()
            }
            // Freeze the elapsed counter once answer text starts: the thinking phase is over
            // even though the stream continues (T18 review F5).
            val thinking = streamed && content.isBlank()
            val stopped = !streamed && message.status == STATUS_STOPPED
            val incomplete = !streamed && message.status == STATUS_ERROR && !(isLast && streamError != null)
            val showActions = isLast && !streaming && lastMessageIsAssistant

            if (reasoning.isNotBlank() || thinking) {
                ThinkingSection(
                    reasoning = reasoning,
                    streaming = thinking,
                    showBeforeReasoning = content.isBlank(),
                )
                Spacer(Modifier.height(12.dp))
            }
            if (content.isNotBlank() || streamed || stopped || incomplete || showActions) {
                AnswerSection(
                    content = content,
                    streaming = streamed,
                    dark = darkTheme,
                    stopped = stopped,
                    incomplete = incomplete,
                    showActions = showActions,
                    onCopy = onCopy,
                    onRegenerate = onRegenerate,
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        if (streamError != null) {
            // 重试 regenerates the last assistant answer; a setup failure with no assistant
            // message to replace offers the message and settings only (T18 review F4).
            StreamErrorCard(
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
}

@Composable
private fun DetailMetaRow(session: SessionEntity, messages: List<MessageEntity>) {
    val colors = LocalAppColors.current
    val todayLabel = stringResource(R.string.history_group_today)
    val yesterdayLabel = stringResource(R.string.history_group_yesterday)
    val timestamp = remember(session.updatedAt, todayLabel, yesterdayLabel) {
        detailTimestamp(
            millis = session.updatedAt,
            now = System.currentTimeMillis(),
            zone = ZoneId.systemDefault(),
            todayLabel = todayLabel,
            yesterdayLabel = yesterdayLabel,
        )
    }
    val turns = remember(messages) { detailTurnCount(messages) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .testTag(DETAIL_META_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (timestamp.isNotEmpty()) {
            Text(text = timestamp, color = colors.muted, fontSize = 13.sp)
        }
        Text(
            text = stringResource(R.string.detail_turns, turns),
            color = colors.muted,
            fontSize = 13.sp,
        )
    }
}

/**
 * The prototype's `.image-card`: a 156dp card whose body is the recognized question, set in the
 * app's body style rather than the prototype's display type. The screenshot only appears from the
 * bottom-right image button, which opens [ImagePreviewDialog]. A missing file keeps the card's
 * shape, says so, and hides the button (M6).
 */
@Composable
internal fun OriginalImageCard(session: SessionEntity, question: String, dark: Boolean) {
    val colors = LocalAppColors.current
    val imageExists = remember(session.imagePath) {
        originalImageExists(session.imagePath) { File(it).exists() }
    }
    var previewing by rememberSaveable(session.id) { mutableStateOf(false) }
    // 44dp of trailing room keeps the question clear of the image button; the missing-screenshot
    // note takes the bottom strip.
    val bottomPadding = if (imageExists) 14 else 40
    val textPadding = Modifier.padding(
        start = 18.dp,
        end = 44.dp,
        top = 14.dp,
        bottom = bottomPadding.dp,
    )
    // A math question is measured by the renderer and the card grows to show all of it; a plain
    // sentence keeps the screenshot stand-in's height and ellipsizes instead.
    val hasMath = questionHasMath(question)
    var questionHeightPx by remember(session.id) { mutableIntStateOf(0) }
    val cardHeight = if (hasMath && questionHeightPx > 0) {
        questionCardHeightDp(questionHeightPx, bottomPadding).dp
    } else {
        QUESTION_CARD_MIN_HEIGHT_DP.dp
    }

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight)
            .testTag(DETAIL_IMAGE_TAG),
    ) {
        if (question.isNotBlank()) {
            if (hasMath) {
                // The recognized question often carries `$…$` math; the card stands in for the
                // screenshot, so render it through the same KaTeX page as the answer instead of
                // showing raw source. Touch stays with the page scroll (static preview).
                AnswerWebView(
                    state = AnswerRenderState(
                        markdown = question,
                        dark = dark,
                        transparent = true,
                        question = true,
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .then(textPadding),
                    onContentHeight = { questionHeightPx = it },
                    interactive = false,
                )
            } else {
                // A plain sentence keeps the app's body style rather than the prototype's
                // oversized `.eq` display type, with an ellipsis when it outgrows the card. It is
                // left-aligned at the answer card's 15.5sp × 1.75 rhythm, matching the math path.
                Text(
                    text = question,
                    color = colors.text,
                    fontSize = 15.5.sp,
                    lineHeight = 27.125.sp,
                    textAlign = TextAlign.Left,
                    maxLines = if (imageExists) 4 else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(textPadding)
                        .align(Alignment.CenterStart),
                )
            }
        }
        if (!imageExists) {
            Text(
                text = stringResource(R.string.detail_image_missing),
                color = colors.muted,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
                    .testTag(DETAIL_IMAGE_MISSING_TAG),
            )
        } else {
            CircleIconButton(
                icon = AnswerIcons.Image,
                contentDescription = stringResource(R.string.detail_show_image),
                onClick = { previewing = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .testTag(DETAIL_IMAGE_ZOOM_TAG),
            )
        }
    }

    if (previewing && imageExists) {
        ImagePreviewDialog(
            path = session.imagePath,
            onDismiss = { previewing = false },
        )
    }
}

/** Full-screen view of the original screenshot; a tap anywhere dismisses. */
@Composable
private fun ImagePreviewDialog(path: String, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .testTag(DETAIL_IMAGE_PREVIEW_TAG),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = remember(path) { File(path) },
                contentDescription = stringResource(R.string.detail_original_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@Composable
private fun ThinkingSection(
    reasoning: String,
    streaming: Boolean,
    showBeforeReasoning: Boolean,
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        ThinkingCard(
            reasoning = reasoning,
            streaming = streaming,
            showBeforeReasoning = showBeforeReasoning,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

@Composable
private fun AnswerSection(
    content: String,
    streaming: Boolean,
    dark: Boolean,
    stopped: Boolean,
    incomplete: Boolean,
    showActions: Boolean,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
) {
    val colors = LocalAppColors.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp),
        ) {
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
                        // Transparent: the glass card supplies the surface and the renderer
                        // switches to the prototype's answer-card typography.
                        state = AnswerRenderState(
                            markdown = content,
                            dark = dark,
                            transparent = true,
                            detail = true,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(answerHeight),
                        onContentHeight = { measuredPx = it },
                        // A wide formula's horizontal drag must scroll the formula, not this page.
                        panArbitration = true,
                    )
                }

                streaming -> Text(
                    text = stringResource(R.string.detail_streaming),
                    color = colors.muted,
                    fontSize = 14.sp,
                )

                else -> Unit
            }

            // The live error card disappears when another session becomes active.
            if (stopped || incomplete) {
                Text(
                    text = stringResource(if (incomplete) R.string.detail_incomplete else R.string.detail_stopped),
                    color = if (incomplete) colors.red else colors.muted,
                    fontSize = if (incomplete) 14.sp else 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            if (showActions) {
                HorizontalDivider(
                    modifier = Modifier.padding(top = 10.dp),
                    thickness = 1.dp,
                    color = colors.line,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppButton(
                        text = stringResource(R.string.detail_copy),
                        onClick = onCopy,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(DETAIL_COPY_TAG),
                        tone = ButtonTone.Secondary,
                        icon = AnswerIcons.Copy,
                        height = 42.dp,
                        radius = 14.dp,
                        fontSize = 14.sp,
                    )
                    AppButton(
                        text = stringResource(R.string.detail_regenerate),
                        onClick = onRegenerate,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(DETAIL_REGENERATE_TAG),
                        tone = ButtonTone.Secondary,
                        icon = AnswerIcons.Refresh,
                        height = 42.dp,
                        radius = 14.dp,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.accentSoft)
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text(
                text = text,
                color = colors.text,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }
    }
}

@Composable
private fun StreamErrorCard(
    message: String,
    actions: Set<RecoveryAction>,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = LocalAppColors.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = message,
                color = colors.red,
                fontSize = 14.sp,
                lineHeight = 21.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (RecoveryAction.RETRY in actions) {
                    AppButton(
                        text = stringResource(R.string.detail_error_retry),
                        onClick = onRetry,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(DETAIL_ERROR_RETRY_TAG),
                        tone = ButtonTone.Secondary,
                        icon = AnswerIcons.Refresh,
                        height = 40.dp,
                        radius = 12.dp,
                        fontSize = 13.sp,
                    )
                }
                when {
                    RecoveryAction.REENTER_KEY in actions -> AppButton(
                        text = stringResource(R.string.detail_error_reenter_key),
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(DETAIL_ERROR_SETTINGS_TAG),
                        tone = ButtonTone.Secondary,
                        icon = AnswerIcons.Key,
                        height = 40.dp,
                        radius = 12.dp,
                        fontSize = 13.sp,
                    )

                    RecoveryAction.SWITCH_MODEL in actions -> AppButton(
                        text = stringResource(R.string.detail_error_switch_model),
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(DETAIL_ERROR_SETTINGS_TAG),
                        tone = ButtonTone.Secondary,
                        icon = AnswerIcons.Gear,
                        height = 40.dp,
                        radius = 12.dp,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

/**
 * The prototype's `.composer`: a gradient scrim pinned to the bottom, a 50dp pill input and a
 * 50dp round accent button (the same circle turns into a stop control while streaming).
 */
@Composable
private fun DetailComposer(
    streaming: Boolean,
    enabled: Boolean,
    actionRejected: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    var text by rememberSaveable { mutableStateOf("") }

    fun submit() {
        if (!enabled || streaming) return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        onSend(trimmed)
        text = ""
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            // `.composer`: the scrim fades to the page background and keeps running under the
            // gesture bar, so no opaque band is left above the transparent navigation bar.
            .background(
                Brush.verticalGradient(
                    0f to colors.meshBase.copy(alpha = 0f),
                    0.4f to colors.meshBase.copy(alpha = 0.96f),
                    1f to colors.meshBase.copy(alpha = 0.96f),
                ),
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 18.dp),
    ) {
        if (actionRejected) {
            Text(
                text = stringResource(R.string.detail_other_stream_busy),
                color = colors.red,
                fontSize = 13.sp,
                modifier = Modifier
                    .padding(start = 6.dp, bottom = 8.dp)
                    .testTag(DETAIL_BUSY_TAG),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            ComposerInput(
                value = text,
                onValueChange = { text = it },
                enabled = enabled && !streaming,
                onSend = { submit() },
                modifier = Modifier.weight(1f),
            )
            if (streaming) {
                RoundComposerButton(
                    icon = AnswerIcons.Stop,
                    contentDescription = stringResource(R.string.detail_stop),
                    onClick = onStop,
                    enabled = true,
                    stop = true,
                    modifier = Modifier.testTag(DETAIL_STOP_TAG),
                )
            } else {
                RoundComposerButton(
                    icon = AnswerIcons.Send,
                    contentDescription = stringResource(R.string.detail_send),
                    onClick = { submit() },
                    enabled = enabled && text.isNotBlank(),
                    stop = false,
                    modifier = Modifier.testTag(DETAIL_SEND_TAG),
                )
            }
        }
    }
}

@Composable
private fun ComposerInput(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    Box(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(colors.card)
            .border(1.dp, colors.line, RoundedCornerShape(25.dp))
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = stringResource(R.string.detail_input_hint),
                color = colors.muted,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(DETAIL_INPUT_TAG),
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
        )
    }
}

/** 50dp round composer action; the accent fill with its glow, or the inverted stop variant. */
@Composable
private fun RoundComposerButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean,
    stop: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && pressed) 0.94f else 1f,
        animationSpec = if (reducedMotion) snap() else tween(120),
        label = "composerPressScale",
    )
    val background = if (stop) colors.text else colors.accentFill
    val contentColor = if (stop) colors.meshBase else colors.onAccent

    Box(
        modifier = modifier
            .size(50.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.5f
            }
            .then(
                if (stop) {
                    Modifier
                } else {
                    // `0 10px 24px rgba(accent, .24)`
                    Modifier.shadow(
                        elevation = 10.dp,
                        shape = CircleShape,
                        clip = false,
                        ambientColor = colors.accent.copy(alpha = 0.24f),
                        spotColor = colors.accent.copy(alpha = 0.24f),
                    )
                },
            )
            .clip(CircleShape)
            .background(background)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun DeleteSessionDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = LocalAppColors.current
    AppDialog(
        title = stringResource(R.string.detail_delete_title),
        onDismiss = onDismiss,
        modifier = Modifier.testTag(DETAIL_DELETE_DIALOG_TAG),
        actions = {
            DialogActionButton(
                text = stringResource(R.string.detail_delete_cancel),
                onClick = onDismiss,
                modifier = Modifier.testTag(DETAIL_DELETE_CANCEL_TAG),
            )
            DialogActionButton(
                text = stringResource(R.string.detail_delete_confirm),
                onClick = onConfirm,
                modifier = Modifier.testTag(DETAIL_DELETE_CONFIRM_TAG),
                tone = ButtonTone.Danger,
            )
        },
    ) {
        Text(
            text = stringResource(R.string.detail_delete_message),
            modifier = Modifier.padding(top = 8.dp),
            color = colors.muted,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        )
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
 * Pure check behind the detail screen's original-image card: a blank path or a predicate that
 * rejects it means the screenshot is gone (M6).
 */
internal fun originalImageExists(path: String, exists: (String) -> Boolean): Boolean =
    path.isNotBlank() && exists(path)

private const val ROLE_USER = "user"
private const val ROLE_ASSISTANT = "assistant"
private const val STATUS_STOPPED = "stopped"
private const val STATUS_ERROR = "error"
