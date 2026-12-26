package com.jacob.answerassistant.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.data.secure.apiKeyId
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The prototype's `.provider-grid`: two equal tiles. The built-in tile shows the provider's
 * model, the custom tile a 自定义 / OpenAI 兼容 pair. The selected tile takes the accent border
 * and the accent-soft fill; its logo chip switches to the accent fill.
 */
@Composable
internal fun ProviderGrid(
    builtIn: ProviderConfig,
    customSelected: Boolean,
    onSelectBuiltIn: () -> Unit,
    onSelectCustom: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 14.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        ProviderTile(
            logo = builtInLogo(builtIn),
            name = builtIn.name,
            sub = builtIn.model,
            selected = !customSelected,
            tag = settingsProviderTag(builtIn.id),
            onClick = onSelectBuiltIn,
            modifier = Modifier.weight(1f),
        )
        ProviderTile(
            logo = "＋",
            name = stringResource(R.string.settings_provider_custom),
            sub = stringResource(R.string.settings_custom_desc_short),
            selected = customSelected,
            tag = settingsProviderTag(CUSTOM_PROVIDER_ID),
            onClick = onSelectCustom,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Short logo text for a built-in provider: the prototype shows `DS` for DeepSeek. */
private fun builtInLogo(provider: ProviderConfig): String = when (provider.id) {
    "deepseek" -> "DS"
    "zhipu" -> "GLM"
    "bailian" -> "QW"
    else -> provider.name.take(2).uppercase()
}

@Composable
private fun ProviderTile(
    logo: String,
    name: String,
    sub: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    Row(
        modifier = modifier
            .fillMaxHeight()
            .testTag(tag)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.line,
                shape = RoundedCornerShape(16.dp),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (selected) colors.accentFill else colors.chip),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = logo,
                color = if (selected) colors.onAccent else colors.text,
                fontSize = 13.sp,
                fontWeight = FontWeight(720),
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                color = colors.text,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight(620),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sub,
                color = colors.muted,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(top = 1.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A draft is never put in saved instance state, logs, or the back stack. */
internal class ProviderDraft(settings: AppSettings) {
    var address by mutableStateOf(settings.customBaseUrl)
        private set
    var model by mutableStateOf(settings.customModel)
    var key by mutableStateOf("")
    var error by mutableStateOf<Int?>(null)

    fun changeAddress(value: String) {
        // A key entered for one endpoint must never be sent to a different one.
        if (apiKeyId(CUSTOM_PROVIDER_ID, value) != apiKeyId(CUSTOM_PROVIDER_ID, address)) key = ""
        address = value
        error = null
    }
}

internal enum class Feedback { Test, Saved, SaveFailed }

internal class ProviderEditor {
    var draft by mutableStateOf<ProviderDraft?>(null)
    var saving by mutableStateOf(false)
    var feedback by mutableStateOf<Feedback?>(null)
    var attempt by mutableIntStateOf(0)
    var fields: LayoutCoordinates? = null
    var screen: LayoutCoordinates? = null

    fun reset() {
        draft = null
        feedback = null
    }
}

/** Observe taps without consuming them. Scrolling and taps inside the editor keep the draft. */
internal fun Modifier.dismissOutsideEditor(editor: ProviderEditor, onCancel: () -> Unit): Modifier {
    if (editor.draft == null) return this
    return onGloballyPositioned { editor.screen = it }.pointerInput(editor) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val screen = editor.screen?.takeIf { it.isAttached } ?: return@awaitEachGesture
            val fields = editor.fields?.takeIf { it.isAttached } ?: return@awaitEachGesture
            if (screen.localBoundingBoxOf(fields).contains(down.position)) return@awaitEachGesture
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull() ?: return@awaitEachGesture
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    return@awaitEachGesture
                }
            } while (change.pressed)
            onCancel()
        }
    }
}

@Composable
internal fun ProviderFields(
    editor: ProviderEditor,
    providerId: String,
    settings: AppSettings,
    keyHint: String?,
    testResult: TestResult,
    onCancel: () -> Unit,
    onTest: () -> Unit,
    onSave: suspend (String, String, String) -> Unit,
) {
    val custom = providerId == CUSTOM_PROVIDER_ID
    val draft = editor.draft
    val keyFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    fun beginEdit(): ProviderDraft {
        editor.feedback = null
        return editor.draft ?: ProviderDraft(settings).also { editor.draft = it }
    }

    fun editKey() {
        beginEdit()
        keyFocus.requestFocus()
    }

    fun save() {
        if (draft == null || editor.saving) return
        val url = draft.address.trim().trimEnd('/')
        val model = draft.model.trim()
        val key = draft.key.trim()
        if (custom) {
            draft.error = customProviderError(url, model)
            if (draft.error != null) return
        }
        editor.saving = true
        editor.attempt++
        editor.feedback = null
        scope.launch {
            try {
                onSave(url, model, key)
                focus.clearFocus()
                editor.draft = null
                editor.feedback = Feedback.Saved
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                editor.feedback = Feedback.SaveFailed
            } finally {
                editor.saving = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { editor.fields = it }
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown && draft != null) {
                    onCancel()
                    true
                } else false
            },
    ) {
        if (custom) {
            CustomFields(
                baseUrlInput = draft?.address ?: settings.customBaseUrl,
                modelInput = draft?.model ?: settings.customModel,
                onBaseUrlChange = { beginEdit().changeAddress(it) },
                onModelChange = {
                    val current = beginEdit()
                    current.model = it
                    current.error = null
                },
                errorRes = draft?.error,
                onFocus = { beginEdit() },
                keyFocus = keyFocus,
                enabled = !editor.saving,
            )
            FieldLabel(
                text = stringResource(R.string.settings_key_label),
                modifier = Modifier
                    .clickable(enabled = !editor.saving, onClick = ::editKey)
                    .padding(start = 2.dp, top = 2.dp),
            )
        }
        KeyField(
            providerId = providerId,
            keyHint = keyHint,
            input = draft?.key,
            onEdit = { beginEdit() },
            onValueChange = { beginEdit().key = it },
            focusRequester = keyFocus,
            enabled = !editor.saving,
            onDone = ::save,
        )
        ProviderActions(
            providerId = providerId,
            editor = editor,
            testResult = testResult,
            onTest = {
                editor.attempt++
                editor.feedback = Feedback.Test
                onTest()
            },
            onEdit = ::editKey,
            onCancel = onCancel,
            onSave = ::save,
        )
    }
}

@Composable
private fun ProviderActions(
    providerId: String,
    editor: ProviderEditor,
    testResult: TestResult,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    val editing = editor.draft != null
    val feedback = editor.feedback
    val result = if (feedback == Feedback.Test) testResult else TestResult.Idle
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(InlineActionGap),
    ) {
        AppButton(
            text = stringResource(if (editing) R.string.settings_cancel else R.string.settings_test_connection),
            onClick = if (editing) onCancel else onTest,
            modifier = Modifier.weight(1f).then(
                if (editing) Modifier else Modifier.testTag(settingsTestTag(providerId)),
            ),
            enabled = !editor.saving && result != TestResult.Testing,
            tone = ButtonTone.Secondary,
            height = Tokens.SmallButtonHeight,
            radius = Tokens.SmallButtonRadius,
            fontSize = 14.sp,
            horizontalPadding = Tokens.SmallButtonHorizontalPadding,
        )
        AppButton(
            text = stringResource(if (editing) R.string.settings_key_save else R.string.settings_key_replace),
            onClick = if (editing) onSave else onEdit,
            modifier = Modifier.weight(1f).testTag(settingsSaveKeyTag(providerId)),
            enabled = !editor.saving,
            tone = ButtonTone.Secondary,
            height = Tokens.SmallButtonHeight,
            radius = Tokens.SmallButtonRadius,
            fontSize = 14.sp,
            horizontalPadding = Tokens.SmallButtonHorizontalPadding,
        )
    }

    // Even identical results from consecutive attempts get a full display interval.
    LaunchedEffect(editor, editor.attempt, feedback, result) {
        if (feedback != null && result != TestResult.Testing) {
            delay(3200)
            editor.feedback = null
        }
    }
    val colors = LocalAppColors.current
    when (feedback) {
        Feedback.Test -> TestStatus(result)
        Feedback.Saved -> StatusLine(stringResource(R.string.settings_config_saved), colors.green)
        Feedback.SaveFailed -> StatusLine(stringResource(R.string.settings_config_save_failed), colors.red)
        null -> Unit
    }
}

@Composable
private fun CustomFields(
    baseUrlInput: String,
    modelInput: String,
    onBaseUrlChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    @StringRes errorRes: Int?,
    onFocus: () -> Unit,
    keyFocus: FocusRequester,
    enabled: Boolean,
) {
    val modelFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LabeledInput(
            label = stringResource(R.string.settings_custom_base_url),
            value = baseUrlInput,
            onValueChange = onBaseUrlChange,
            placeholder = "https://api.example.com/v1",
            keyboardType = KeyboardType.Uri,
            tag = SETTINGS_CUSTOM_BASE_URL_TAG,
            nextFocus = modelFocus,
            onFocus = onFocus,
            enabled = enabled,
        )
        LabeledInput(
            label = stringResource(R.string.settings_custom_model),
            value = modelInput,
            onValueChange = onModelChange,
            placeholder = "deepseek-chat",
            keyboardType = KeyboardType.Text,
            tag = SETTINGS_CUSTOM_MODEL_TAG,
            focusRequester = modelFocus,
            nextFocus = keyFocus,
            onFocus = onFocus,
            enabled = enabled,
        )
        if (errorRes != null) {
            Text(
                text = stringResource(errorRes),
                color = LocalAppColors.current.red,
                fontSize = 13.sp,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .testTag(SETTINGS_CUSTOM_ERROR_TAG),
            )
        }
    }
}

@Composable
private fun LabeledInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    tag: String,
    onFocus: () -> Unit,
    enabled: Boolean,
    nextFocus: FocusRequester,
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    val colors = LocalAppColors.current
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label, Modifier.clickable(enabled = enabled) { focusRequester.requestFocus() })
        BasicTextField(
            value = value,
            enabled = enabled,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = colors.text, fontSize = 14.sp),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { nextFocus.requestFocus() }),
            modifier = Modifier
                .fillMaxWidth()
                .height(FieldHeight)
                .clip(FieldShape)
                .background(colors.card)
                .border(
                    width = 1.dp,
                    color = if (focused) colors.accent else colors.line,
                    shape = FieldShape,
                )
                .testTag(tag)
                .semantics { contentDescription = label }
                .focusRequester(focusRequester)
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocus()
                },
            decorationBox = { inner ->
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.muted.copy(alpha = 0.7f),
                            fontSize = 14.sp,
                        )
                    }
                    inner()
                }
            },
        )
    }
}

/** Keep the same focus target while swapping the masked preview for a blank password input. */
@Composable
private fun KeyField(
    providerId: String,
    keyHint: String?,
    input: String?,
    onEdit: () -> Unit,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester,
    enabled: Boolean,
    onDone: () -> Unit,
) {
    val colors = LocalAppColors.current
    val editing = input != null
    val shape = RoundedCornerShape(14.dp)
    val label = stringResource(R.string.settings_key_label)
    val style = TextStyle(
        color = colors.text,
        fontSize = 14.sp,
        fontFamily = FontFamily.Monospace,
        letterSpacing = 0.5.sp,
    )
    BasicTextField(
        value = input.orEmpty(),
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(colors.accent),
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 14.dp)
            .height(KeyFieldHeight)
            .clip(shape)
            .background(if (editing) colors.card else colors.chip)
            .border(1.dp, if (editing) colors.accent else colors.line, shape)
            .testTag(settingsKeyFieldTag(providerId))
            .semantics { contentDescription = label }
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onEdit() },
        decorationBox = { inner ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (!editing && keyHint != null) {
                        SavedKeyHint(keyHint, style, Modifier.testTag(settingsKeyHintTag(providerId)))
                    } else if (!editing) {
                        Text(
                            text = stringResource(R.string.settings_key_empty),
                            color = colors.muted.copy(alpha = 0.8f),
                            style = style,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag(settingsKeyHintTag(providerId)),
                        )
                    } else if (input.isEmpty()) {
                        Text(
                            text = stringResource(R.string.settings_key_input_hint),
                            color = colors.muted.copy(alpha = 0.7f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (!editing && keyHint != null) {
                    Text(
                        text = stringResource(R.string.settings_key_saved),
                        color = colors.green,
                        fontSize = 13.sp,
                        fontWeight = FontWeight(600),
                    )
                }
            }
        },
    )
}

@Composable
private fun SavedKeyHint(hint: String, style: TextStyle, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        // Shorten the mask first so the identifying suffix fits even at larger font scales.
        val full = maskedKeyHint(hint, "••••••••••••••••")
        val fits = measurer.measure(full, style = style, maxLines = 1).size.width <= constraints.maxWidth
        Text(
            text = if (fits) full else maskedKeyHint(hint),
            modifier = modifier,
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TestStatus(result: TestResult) {
    val colors = LocalAppColors.current
    when (result) {
        TestResult.Idle -> Unit

        TestResult.Testing -> StatusLine(stringResource(R.string.settings_testing), colors.muted)

        TestResult.Ok -> StatusLine(stringResource(R.string.settings_test_ok), colors.green)

        is TestResult.Failed -> StatusLine(stringResource(result.messageRes), colors.red)
    }
}

@Composable
private fun StatusLine(text: String, color: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.padding(start = 2.dp, top = 2.dp, end = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Text(text = text, color = color, fontSize = 13.sp, lineHeight = 18.sp)
    }
}
