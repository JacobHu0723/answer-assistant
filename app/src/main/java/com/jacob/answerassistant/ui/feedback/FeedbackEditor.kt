package com.jacob.answerassistant.ui.feedback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.jacob.answerassistant.designsystem.component.CircleIconButton
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.component.raisedSurface
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors

@Composable
internal fun FeedbackEditor(
    state: FeedbackState,
    onEdit: (FeedbackState) -> Unit,
    compact: Boolean,
    onPick: () -> Unit,
) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FeedbackKind.entries.forEach { option ->
            val selected = option == state.kind
            val tint = if (selected) colors.accent else colors.muted
            Column(
                Modifier.weight(1f)
                    .raisedSurface(RoundedCornerShape(19.dp), if (selected) colors.accentFill else colors.card, 4.dp)
                    .selectable(selected, enabled = !state.busy, role = Role.RadioButton) {
                        onEdit(state.copy(kind = option))
                    }
                    .padding(vertical = if (compact) 8.dp else 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(option.icon, null, tint = tint, modifier = Modifier.size(23.dp))
                Text(
                    option.label, color = if (selected) colors.onAccent else colors.text,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = if (compact) 11.dp else 15.dp)) {
            BasicTextField(
                value = state.text,
                onValueChange = { if (it.length <= 2000) onEdit(state.copy(text = it)) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 84.dp else 144.dp).testTag("feedback_text")
                    .semantics { contentDescription = "反馈内容" },
                maxLines = 10,
                textStyle = TextStyle(color = colors.text, fontSize = 16.sp, lineHeight = 24.sp),
                cursorBrush = SolidColor(colors.accent),
                decorationBox = { field ->
                    Box {
                        if (state.text.isEmpty()) {
                            Text(state.kind.hint, color = colors.muted, fontSize = 15.sp, lineHeight = 23.sp)
                        }
                        field()
                    }
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.weight(1f)) { Attachment(state, onEdit, onPick, compact) }
                Text(
                    state.text.length.toString() + " / 2000",
                    color = if (state.text.length >= 2000) colors.accent else colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun Attachment(state: FeedbackState, onEdit: (FeedbackState) -> Unit, onPick: () -> Unit, compact: Boolean) {
    val colors = LocalAppColors.current
    val image = state.image
    if (image == null) {
        Row(
            Modifier.clip(CircleShape).background(colors.chip)
                .clickable(enabled = !state.busy, role = Role.Button, onClick = onPick)
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(AnswerIcons.Image, null, modifier = Modifier.size(19.dp), tint = colors.accent)
            Text(if (state.preparing) "处理中…" else "添加图片", color = colors.text,
                fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        return
    }
    var preview by remember(image) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AsyncImage(
            model = image,
            contentDescription = "预览待提交的图片",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(if (compact) 50.dp else 66.dp)
                .clip(RoundedCornerShape(14.dp)).background(colors.chip)
                .clickable(enabled = !state.busy, role = Role.Button) { preview = true },
        )
        if (!state.busy) {
            CircleIconButton(AnswerIcons.Close, "移除图片", {
                onEdit(state.copy(image = null, accepted = false))
            }, plain = true)
        }
    }
    if (preview) {
        Dialog(onDismissRequest = { preview = false }) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AsyncImage(
                    model = image,
                    contentDescription = "完整图片",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).clip(RoundedCornerShape(16.dp)),
                )
                CircleIconButton(AnswerIcons.Close, "关闭预览", { preview = false })
            }
        }
    }
}

@Composable
internal fun PublicConsent(state: FeedbackState, onEdit: (FeedbackState) -> Unit) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .toggleable(state.accepted, enabled = !state.busy, role = Role.Checkbox) {
                onEdit(state.copy(accepted = it))
            }
            .testTag("feedback_consent").padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(
            checked = state.accepted, onCheckedChange = null, enabled = !state.busy,
            colors = CheckboxDefaults.colors(
                checkedColor = colors.accent, checkmarkColor = colors.cardSolid, uncheckedColor = colors.muted,
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (state.image == null) "同意在 GitHub 公开反馈" else "同意在 GitHub 公开反馈和图片",
                color = colors.text, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (state.image == null) "请勿填写密钥或个人信息。"
                else "请先遮挡隐私。图片保留 90 天，第三方可能缓存。",
                color = colors.muted, fontSize = 13.sp, lineHeight = 19.sp,
            )
        }
    }
}
