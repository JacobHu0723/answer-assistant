package com.jacob.answerassistant.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/**
 * The prototype's `.provider-grid`: two equal tiles. The built-in tile shows the provider's
 * model, the custom tile a 自定义 / OpenAI 兼容 pair. The selected tile takes the accent border
 * and the accent-soft fill; its logo chip switches to the accent fill.
 */
@Composable
internal fun ProviderGrid(
    builtIn: ProviderConfig,
    builtInSelected: Boolean,
    customSelected: Boolean,
    onSelectBuiltIn: () -> Unit,
    onSelectCustom: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        ProviderTile(
            logo = builtInLogo(builtIn),
            name = builtIn.name,
            sub = builtIn.model,
            selected = builtInSelected,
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
            .testTag(tag)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.line,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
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
                fontWeight = FontWeight(620),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sub,
                color = colors.muted,
                fontSize = 11.5.sp,
                modifier = Modifier.padding(top = 1.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The prototype's `.custom-fields`: 模型地址 / 模型名称 / API Key stacked with a 10dp gap. Values
 * commit on the keyboard's Done action or when the field loses focus, so the card has no save
 * button of its own.
 */
@Composable
internal fun CustomFields(
    baseUrl: String,
    model: String,
    @StringRes errorRes: Int?,
    onCommit: (String, String) -> Unit,
) {
    var baseUrlInput by remember(baseUrl) { mutableStateOf(baseUrl) }
    var modelInput by remember(model) { mutableStateOf(model) }
    var baseUrlFocused by remember { mutableStateOf(false) }
    var modelFocused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LabeledInput(
            label = stringResource(R.string.settings_custom_base_url),
            value = baseUrlInput,
            onValueChange = { baseUrlInput = it },
            placeholder = "https://api.example.com/v1",
            keyboardType = KeyboardType.Uri,
            tag = SETTINGS_CUSTOM_BASE_URL_TAG,
            onFocusChanged = { focused ->
                if (baseUrlFocused && !focused) onCommit(baseUrlInput.trim(), modelInput.trim())
                baseUrlFocused = focused
            },
            onDone = { onCommit(baseUrlInput.trim(), modelInput.trim()) },
        )
        LabeledInput(
            label = stringResource(R.string.settings_custom_model),
            value = modelInput,
            onValueChange = { modelInput = it },
            placeholder = "deepseek-chat",
            keyboardType = KeyboardType.Text,
            tag = SETTINGS_CUSTOM_MODEL_TAG,
            onFocusChanged = { focused ->
                if (modelFocused && !focused) onCommit(baseUrlInput.trim(), modelInput.trim())
                modelFocused = focused
            },
            onDone = { onCommit(baseUrlInput.trim(), modelInput.trim()) },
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
    onFocusChanged: (Boolean) -> Unit,
    onDone: () -> Unit,
) {
    val colors = LocalAppColors.current
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        Box(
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
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.text, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    keyboardType = keyboardType,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(tag)
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocusChanged(it.isFocused)
                    },
                decorationBox = { inner ->
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.muted.copy(alpha = 0.7f),
                            fontSize = 14.sp,
                        )
                    }
                    inner()
                },
            )
        }
    }
}

/**
 * The prototype's `.key-field`: a 48dp monospace box with a green 已保存 tail. The box is
 * editable in place, so a new key is typed straight into it; [onSave] runs from the second
 * inline button, which reads 保存 while text is present and 更换 Key otherwise.
 */
@Composable
internal fun KeyField(
    providerId: String,
    keyHint: String?,
    testResult: TestResult,
    onSave: (String) -> Unit,
    onTest: (String) -> Unit,
) {
    var keyInput by remember(providerId) { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 14.dp)
                .height(KeyFieldHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(LocalAppColors.current.chip)
                .border(
                    width = 1.dp,
                    color = LocalAppColors.current.line,
                    shape = RoundedCornerShape(14.dp),
                )
                .padding(horizontal = 15.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                singleLine = true,
                textStyle = TextStyle(
                    color = LocalAppColors.current.text,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 0.5.sp,
                ),
                cursorBrush = SolidColor(LocalAppColors.current.accent),
                visualTransformation = if (keyInput.isEmpty()) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (keyInput.isNotBlank()) {
                            onSave(keyInput)
                            keyInput = ""
                        }
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(settingsKeyFieldTag(providerId)),
                decorationBox = { inner ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (keyInput.isEmpty()) {
                                Text(
                                    text = keyHint?.let { maskedKeyHint(it) }
                                        ?: stringResource(R.string.settings_key_input_hint),
                                    color = if (keyHint != null) {
                                        LocalAppColors.current.text
                                    } else {
                                        LocalAppColors.current.muted
                                    },
                                    fontSize = 14.sp,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 0.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag(settingsKeyHintTag(providerId)),
                                )
                            }
                            inner()
                        }
                        if (keyInput.isEmpty() && keyHint != null) {
                            Text(
                                text = stringResource(R.string.settings_key_saved),
                                color = LocalAppColors.current.green,
                                fontSize = 13.sp,
                                fontWeight = FontWeight(600),
                            )
                        }
                    }
                },
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(InlineActionGap),
        ) {
            AppButton(
                // The prototype's button always reads 测试连接; progress and the outcome are
                // reported on the status line below, so the label must not duplicate them.
                text = stringResource(R.string.settings_test_connection),
                onClick = { onTest(keyInput) },
                modifier = Modifier
                    .weight(1f)
                    .testTag(settingsTestTag(providerId)),
                tone = ButtonTone.Secondary,
                enabled = testResult != TestResult.Testing,
                height = Tokens.SmallButtonHeight,
                radius = Tokens.SmallButtonRadius,
                fontSize = 14.sp,
                horizontalPadding = Tokens.SmallButtonHorizontalPadding,
            )
            if (keyInput.isNotBlank()) {
                AppButton(
                    text = stringResource(R.string.settings_key_save),
                    onClick = {
                        onSave(keyInput)
                        keyInput = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(settingsSaveKeyTag(providerId)),
                    tone = ButtonTone.Secondary,
                    height = Tokens.SmallButtonHeight,
                    radius = Tokens.SmallButtonRadius,
                    fontSize = 14.sp,
                    horizontalPadding = Tokens.SmallButtonHorizontalPadding,
                )
            } else {
                AppButton(
                    text = stringResource(R.string.settings_key_replace),
                    onClick = {},
                    modifier = Modifier
                        .weight(1f)
                        .testTag(settingsSaveKeyTag(providerId)),
                    tone = ButtonTone.Secondary,
                    enabled = false,
                    height = Tokens.SmallButtonHeight,
                    radius = Tokens.SmallButtonRadius,
                    fontSize = 14.sp,
                    horizontalPadding = Tokens.SmallButtonHorizontalPadding,
                )
            }
        }

        TestStatus(testResult)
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
        modifier = Modifier.padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color),
        )
        Text(text = text, color = color, fontSize = 13.sp)
    }
}
