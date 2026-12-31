package com.jacob.answerassistant.ui.feedback

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.AppSwitch
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.CircleIconButton
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.ui.settings.RowTail
import com.jacob.answerassistant.ui.settings.SettingsGroupCard
import com.jacob.answerassistant.ui.settings.SettingsRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FeedbackScreen(onBack: () -> Unit, viewModel: FeedbackViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val handler = LocalUriHandler.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        picking = false
        uri?.let(viewModel::selectPhoto)
    }
    val challenge by viewModel.challenge.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        FeedbackContent(
            state = state,
            device = viewModel.device,
            onEdit = viewModel::edit,
            onSubmit = viewModel::submit,
            onBack = { if (state.verifying) viewModel.cancelVerification() else onBack() },
            onPick = {
                if (!picking && !viewModel.state.value.busy) {
                    picking = true
                    try {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } catch (_: ActivityNotFoundException) {
                        picking = false
                        Toast.makeText(context, "无法打开图片选择器", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onOpen = { item ->
                try {
                    handler.openUri(item.link)
                } catch (_: IllegalArgumentException) {
                    Toast.makeText(context, "无法打开浏览器，请检查默认浏览器设置", Toast.LENGTH_SHORT).show()
                }
            },
        )
        challenge?.let { request ->
            key(request) {
                FeedbackVerification(
                    request = request,
                    waiting = state.verifying,
                    onResult = { viewModel.verified(request, it) },
                    onCancel = viewModel::cancelVerification,
                )
            }
        }
    }
}

private enum class FeedbackPage { Editor, Receipt, History }

// Retain the outgoing draft/receipt during the fade, without animating each keystroke.
private data class FeedbackFrame(val page: FeedbackPage, val state: FeedbackState)

@Composable
internal fun FeedbackContent(
    state: FeedbackState,
    device: String,
    onEdit: (FeedbackState) -> Unit,
    onSubmit: () -> Unit,
    onPick: () -> Unit,
    onBack: () -> Unit,
    onOpen: (FeedbackReceipt) -> Unit,
) {
    val colors = LocalAppColors.current
    val focus = LocalFocusManager.current
    val compact = LocalConfiguration.current.screenHeightDp < 700
    var history by rememberSaveable { mutableStateOf(false) }
    val back = {
        if (history) history = false else if (!state.submitting) onBack()
    }
    BackHandler(enabled = history || state.submitting) { back() }
    val reduced = rememberReducedMotion()
    val page = when {
        history -> FeedbackPage.History
        state.receipt != null -> FeedbackPage.Receipt
        else -> FeedbackPage.Editor
    }
    // Keep the form's scroll position while browsing history. A fresh draft starts at the top.
    val scroll = key(state.history.firstOrNull()?.number) { rememberScrollState() }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = Tokens.PageHorizontalPadding)) {
        Row(
            Modifier.fillMaxWidth().padding(
                top = if (compact) 6.dp else 14.dp,
                bottom = if (compact) 12.dp else 18.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIconButton(AnswerIcons.ChevronLeft, "返回", back)
            Crossfade(
                targetState = history,
                animationSpec = tween(if (reduced) 0 else Tokens.SelectionDurationMs),
                modifier = Modifier.weight(1f),
                label = "feedbackTitle",
            ) { inHistory ->
                Text(
                    if (inHistory) "我的反馈" else stringResource(R.string.feedback_title),
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.text, fontSize = 18.sp, fontWeight = FontWeight(680),
                    textAlign = TextAlign.Center,
                )
            }
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !history && !state.busy,
                    enter = if (reduced) EnterTransition.None else
                        fadeIn(tween(140)) + scaleIn(tween(180, easing = Tokens.EaseOut), initialScale = .85f),
                    exit = if (reduced) ExitTransition.None else
                        fadeOut(tween(100)) + scaleOut(tween(110), targetScale = .85f),
                ) {
                    CircleIconButton(AnswerIcons.Clock, "我的反馈", {
                        if (!state.busy) {
                            focus.clearFocus()
                            history = true
                        }
                    })
                }
            }
        }
        AnimatedContent(
            targetState = FeedbackFrame(page, state),
            contentKey = { it.page },
            transitionSpec = {
                val forward = targetState.page.ordinal > initialState.page.ordinal
                (feedbackEnter(forward, reduced) togetherWith feedbackExit(forward, reduced)).using(null)
            },
            modifier = Modifier.fillMaxWidth().weight(1f),
            label = "feedbackPage",
        ) { frame ->
            val active = frame.page == page
            when (frame.page) {
                FeedbackPage.History -> FeedbackHistory(frame.state.history) { if (active) onOpen(it) }
                FeedbackPage.Receipt -> ReceiptCard(
                    checkNotNull(frame.state.receipt),
                    onOpen = { if (active) onOpen(it) },
                    onNew = { if (active) onEdit(FeedbackState(history = frame.state.history)) },
                )
                FeedbackPage.Editor -> FeedbackForm(
                    state = frame.state, device = device, compact = compact, scroll = remember { scroll },
                    onEdit = { if (active) onEdit(it) },
                    onSubmit = { if (active) onSubmit() },
                    onPick = { if (active) onPick() },
                )
            }
        }
    }
}

@Composable
private fun FeedbackForm(
    state: FeedbackState,
    device: String,
    compact: Boolean,
    scroll: ScrollState,
    onEdit: (FeedbackState) -> Unit,
    onSubmit: () -> Unit,
    onPick: () -> Unit,
) {
    val colors = LocalAppColors.current
    val focus = LocalFocusManager.current
    Column(
        Modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp),
    ) {
        FeedbackEditor(state, onEdit, compact, onPick = {
            focus.clearFocus()
            onPick()
        })
        val setDevice: (Boolean) -> Unit = { enabled ->
            if (!state.busy) onEdit(state.copy(includeDevice = enabled, accepted = false))
        }
        SettingsGroupCard(
            topPadding = if (compact) 0.dp else 6.dp,
            bottomPadding = if (compact) 0.dp else 6.dp,
        ) {
            SettingsRow(
                icon = AnswerIcons.Gear,
                title = "附带设备信息",
                subtitle = device,
                divider = false,
                onClick = { setDevice(!state.includeDevice) },
            ) {
                AppSwitch(state.includeDevice, setDevice)
            }
        }
        PublicConsent(state, onEdit)
        state.error?.let {
            Text(
                it, color = colors.red, fontSize = 14.sp, lineHeight = 21.sp,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                textAlign = TextAlign.Center,
            )
        }
        AppButton(
            text = if (state.submitting || state.verifying) "提交中…" else "提交",
            icon = AnswerIcons.Send,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.canSend,
            onClick = {
                focus.clearFocus()
                onSubmit()
            },
        )
    }
}

internal val FeedbackKind.icon: ImageVector
    get() = when (this) {
        FeedbackKind.Bug -> AnswerIcons.Warn
        FeedbackKind.Idea -> AnswerIcons.Spark
        FeedbackKind.Other -> AnswerIcons.Feedback
    }

@Composable
private fun FeedbackHistory(history: List<FeedbackReceipt>, onOpen: (FeedbackReceipt) -> Unit) {
    val colors = LocalAppColors.current
    val format = remember { SimpleDateFormat("yyyy.MM.dd  HH:mm", Locale.CHINA) }
    if (history.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 74.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Badge(AnswerIcons.Feedback)
            Text("还没有反馈", color = colors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("在这台设备提交后，可在这里查看进度", color = colors.muted,
                fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
        }
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(history, key = { it.number }) { receipt ->
                SettingsGroupCard {
                    SettingsRow(
                        icon = receipt.kind.icon,
                        title = receipt.kind.label + "  #" + receipt.number,
                        subtitle = format.format(Date(receipt.time)),
                        divider = false,
                        onClick = { onOpen(receipt) },
                    ) {
                        RowTail("GitHub", icon = AnswerIcons.ChevronRight)
                    }
                }
            }
            item {
                Text(
                    "仅显示本机最近 100 条记录", modifier = Modifier.fillMaxWidth().padding(14.dp),
                    color = colors.muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ReceiptCard(receipt: FeedbackReceipt, onOpen: (FeedbackReceipt) -> Unit, onNew: () -> Unit) {
    val colors = LocalAppColors.current
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassCard(Modifier.fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Badge(AnswerIcons.Check)
                Text("反馈已提交", fontSize = 22.sp, color = colors.text, fontWeight = FontWeight.Bold)
                Text("GitHub Issue #" + receipt.number, fontSize = 15.sp, color = colors.muted,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
        Spacer(Modifier.height(2.dp))
        AppButton("查看进度", { onOpen(receipt) }, Modifier.fillMaxWidth(), icon = AnswerIcons.Feedback)
        AppButton("再写一条", onNew, Modifier.fillMaxWidth(), tone = ButtonTone.Secondary)
    }
}

@Composable
private fun Badge(icon: ImageVector) {
    val colors = LocalAppColors.current
    Icon(
        icon, null, tint = colors.accent,
        modifier = Modifier.padding(bottom = 16.dp).size(68.dp)
            .background(colors.accentSoft, CircleShape).padding(16.dp),
    )
}
