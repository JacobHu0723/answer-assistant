package com.jacob.answerassistant.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jacob.answerassistant.BuildConfig
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.secure.apiKeyId
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.component.PageTitle
import com.jacob.answerassistant.designsystem.component.ScreenEnter
import com.jacob.answerassistant.designsystem.component.SectionTitle
import com.jacob.answerassistant.designsystem.component.TabBarSpacer
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionTarget
import com.jacob.answerassistant.update.UpdateUiState
import kotlinx.coroutines.delay

/** Test tags used by [SettingsScreen]; the screen can be tested without Hilt. */
const val SETTINGS_QUICK_MODE_TAG = "settings_quick_mode"
const val SETTINGS_THEME_SYSTEM_TAG = "settings_theme_system"
const val SETTINGS_THEME_LIGHT_TAG = "settings_theme_light"
const val SETTINGS_THEME_DARK_TAG = "settings_theme_dark"
const val SETTINGS_CUSTOM_BASE_URL_TAG = "settings_custom_base_url"
const val SETTINGS_CUSTOM_MODEL_TAG = "settings_custom_model"
const val SETTINGS_CUSTOM_ERROR_TAG = "settings_custom_error"
const val SETTINGS_CLEAR_ALL_KEYS_TAG = "settings_clear_all_keys"
const val SETTINGS_CLEAR_ALL_CONFIRM_TAG = "settings_clear_all_confirm"
const val SETTINGS_CLEAR_ALL_CANCEL_TAG = "settings_clear_all_cancel"
const val SETTINGS_PERMISSION_OVERLAY_TAG = "settings_permission_overlay"
const val SETTINGS_PERMISSION_OVERLAY_STATUS_TAG = "settings_permission_overlay_status"
const val SETTINGS_PERMISSION_NOTIFICATIONS_TAG = "settings_permission_notifications"
const val SETTINGS_PERMISSION_NOTIFICATIONS_STATUS_TAG =
    "settings_permission_notifications_status"
const val SETTINGS_PERMISSION_BATTERY_TAG = "settings_permission_battery"
const val SETTINGS_PERMISSION_BATTERY_STATUS_TAG = "settings_permission_battery_status"
const val SETTINGS_ABOUT_LICENSES_TAG = "settings_about_licenses"
const val SETTINGS_ABOUT_DIALOG_TAG = "settings_about_dialog"
const val SETTINGS_ABOUT_DIALOG_CLOSE_TAG = "settings_about_dialog_close"
const val SETTINGS_UPDATE_ROW_TAG = "settings_update_row"
const val SETTINGS_UPDATE_STATUS_TAG = "settings_update_status"
const val SETTINGS_UPDATE_ERROR_TAG = "settings_update_error"
const val SETTINGS_UPDATE_RETRY_TAG = "settings_update_retry"
const val SETTINGS_UPDATE_DIALOG_TAG = "settings_update_dialog"
const val SETTINGS_UPDATE_DIALOG_NOTES_TAG = "settings_update_dialog_notes"
const val SETTINGS_UPDATE_DIALOG_DOWNLOAD_TAG = "settings_update_dialog_download"
const val SETTINGS_UPDATE_DIALOG_CANCEL_TAG = "settings_update_dialog_cancel"

private const val KEY_HINT_MASK = "••••"
private const val KEY_HINT_SUFFIX_LENGTH = 4

fun settingsProviderTag(providerId: String): String = "settings_provider_$providerId"

fun settingsKeyFieldTag(providerId: String): String = "settings_key_$providerId"

/** The 更换 Key / 保存 Key action beside the key field. */
fun settingsSaveKeyTag(providerId: String): String = "settings_save_key_$providerId"

fun settingsTestTag(providerId: String): String = "settings_test_$providerId"

fun settingsKeyHintTag(providerId: String): String = "settings_key_hint_$providerId"

/**
 * Defense in depth: re-masks any hint the screen is handed, so a caller bug that passes a full
 * key can never render it. Only a pre-masked hint can carry the literal sk- prefix.
 */
internal fun maskedKeyHint(hint: String, mask: String = KEY_HINT_MASK): String {
    val prefix = if (hint.startsWith("sk-$KEY_HINT_MASK")) "sk-" else ""
    val value = hint.removePrefix(prefix)
    val suffix = when {
        value.startsWith(KEY_HINT_MASK) -> value.removePrefix(KEY_HINT_MASK).takeLast(KEY_HINT_SUFFIX_LENGTH)
        value.removePrefix("sk-").length <= KEY_HINT_SUFFIX_LENGTH -> ""
        else -> value.takeLast(KEY_HINT_SUFFIX_LENGTH)
    }
    return prefix + mask + suffix
}

internal const val CUSTOM_PROVIDER_ID = "custom"

/**
 * Settings screen (R52, R55, R58), ported from the prototype's `#screen-settings`: the 模型与 Key
 * card with a two-column provider grid (DeepSeek / 自定义) that expands the custom endpoint and
 * key fields inline, the 快速模式 switch, the appearance segmented control, the permission
 * check rows, 关于 and the closing privacy note. Unsaved edits live only in this composition.
 *
 * A key is only ever shown as the masked hint from [keyHints]; the input field uses a password
 * transformation and is cleared locally after save.
 */
@Composable
fun SettingsScreen(
    builtInProvider: ProviderConfig = ProviderPresets.deepSeek,
    settings: AppSettings = AppSettings(),
    testResult: TestResult = TestResult.Idle,
    keyHints: Map<String, String?> = emptyMap(),
    onSaveKey: suspend (String, String) -> Unit = { _, _ -> },
    onSaveCustom: suspend (String, String) -> Unit = { _, _ -> },
    onSaveCustomKey: suspend (String, String, String) -> Unit = { _, _, _ -> },
    onTestCustomConnection: (String, String, String) -> Unit = { _, _, _ -> },
    onTestConnection: (String, String) -> Unit = { _, _ -> },
    onSelectProvider: (String, String) -> Unit = { _, _ -> },
    onSetQuickMode: (Boolean) -> Unit = {},
    onSetTheme: (Boolean, Boolean) -> Unit = { _, _ -> },
    onClearAllKeys: () -> Unit = {},
    permissionStatus: PermissionStatus = PermissionStatus(false, false, false),
    onRefreshPermissions: () -> Unit = {},
    onOpenPermission: (PermissionTarget) -> Unit = {},
    appVersion: String = BuildConfig.VERSION_NAME,
    updateState: UpdateUiState = UpdateUiState.Idle,
    onCheckUpdates: (Boolean) -> Unit = {},
    onFeedback: () -> Unit = {},
    onDownloadAndInstall: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val customSelected = settings.defaultProviderId == CUSTOM_PROVIDER_ID
    // The selected tile follows the visible form, even before the first custom save.
    var customExpanded by remember(settings.defaultProviderId) { mutableStateOf(customSelected) }
    val providerId = if (customExpanded) CUSTOM_PROVIDER_ID else builtInProvider.id
    val editor = remember(providerId) { ProviderEditor() }
    val focus = LocalFocusManager.current

    fun cancelEdit() {
        if (editor.saving) return
        if (editor.draft != null) focus.clearFocus()
        editor.reset()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshPermissions() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { cancelEdit() }
    BackHandler(enabled = editor.draft != null) { cancelEdit() }

    ScreenEnter(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .dismissOutsideEditor(editor, ::cancelEdit)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Tokens.PageHorizontalPadding),
        ) {
            PageTitle(
                text = stringResource(R.string.settings_title),
                modifier = Modifier.padding(top = 8.dp),
            )

            SectionTitle(stringResource(R.string.settings_section_models))
            GlassCard {
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                    ProviderGrid(
                        builtIn = builtInProvider,
                        customSelected = customExpanded,
                        onSelectBuiltIn = {
                            cancelEdit()
                            customExpanded = false
                            onSelectProvider(builtInProvider.id, builtInProvider.model)
                        },
                        onSelectCustom = {
                            cancelEdit()
                            customExpanded = true
                            if (settings.customBaseUrl.isNotBlank() && settings.customModel.isNotBlank()) {
                                onSelectProvider(CUSTOM_PROVIDER_ID, settings.customModel)
                            }
                        },
                    )
                    ProviderFields(
                        editor = editor,
                        providerId = providerId,
                        settings = settings,
                        keyHint = keyHints[apiKeyId(providerId, settings.customBaseUrl)],
                        testResult = testResult,
                        onCancel = ::cancelEdit,
                        onTest = {
                            if (customExpanded) {
                                onTestCustomConnection(settings.customBaseUrl, settings.customModel, "")
                            } else {
                                onTestConnection(providerId, "")
                            }
                        },
                        onSave = { url, model, key ->
                            when {
                                providerId != CUSTOM_PROVIDER_ID -> {
                                    if (key.isNotEmpty()) onSaveKey(providerId, key)
                                }
                                key.isEmpty() -> onSaveCustom(url, model)
                                else -> onSaveCustomKey(url, model, key)
                            }
                        },
                    )
                    ClearAllKeysRow(onClearAllKeys = {
                        cancelEdit()
                        onClearAllKeys()
                    })
                }
            }

            SectionTitle(stringResource(R.string.settings_section_thinking))
            SettingsGroupCard {
                QuickModeRow(enabled = settings.quickMode, onToggle = onSetQuickMode)
            }

            SectionTitle(stringResource(R.string.settings_section_appearance))
            SettingsGroupCard(topPadding = 12.dp, bottomPadding = 14.dp) {
                ThemeSelector(settings = settings, onSetTheme = onSetTheme)
            }

            SectionTitle(stringResource(R.string.settings_section_permissions))
            SettingsGroupCard {
                PermissionCheckRows(status = permissionStatus, onOpenPermission = onOpenPermission)
            }

            SectionTitle(stringResource(R.string.settings_section_about))
            SettingsGroupCard {
                AboutRows(
                    appVersion = appVersion,
                    updateState = updateState,
                    onCheckUpdates = onCheckUpdates,
                    onFeedback = onFeedback,
                    onDownloadAndInstall = onDownloadAndInstall,
                )
            }

            PrivacyNotice()

            // Reserve the floating tab bar's footprint so it cannot cover the last rows.
            TabBarSpacer()
        }
    }
}

/** The prototype's `.settings-group`: a card with 6dp vertical and 16dp horizontal padding. */
@Composable
internal fun SettingsGroupCard(
    modifier: Modifier = Modifier,
    topPadding: androidx.compose.ui.unit.Dp = 6.dp,
    bottomPadding: androidx.compose.ui.unit.Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(
                start = 16.dp,
                end = 16.dp,
                top = topPadding,
                bottom = bottomPadding,
            ),
            content = content,
        )
    }
}

/**
 * The prototype's `.row`: a 34dp icon chip, a 15sp title with an optional 13sp subtitle, and a
 * right-aligned tail. A hairline separates rows; the last row in a group drops it.
 */
@Composable
internal fun SettingsRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    divider: Boolean = true,
    onClick: () -> Unit,
    tail: @Composable RowScope.() -> Unit = {},
) {
    val colors = LocalAppColors.current
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactions,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .drawBehind {
                if (divider) {
                    drawLine(
                        color = colors.line,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            RowIcon(icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = colors.text,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(620),
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        color = colors.muted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            tail()
        }
        SettingsRowFeedback(interactions, Modifier.matchParentSize())
    }
}

/** A short pulse at the actual press location, independent of how long the row is held. */
@Composable
private fun SettingsRowFeedback(interactions: InteractionSource, modifier: Modifier) {
    val colors = LocalAppColors.current
    val focused by interactions.collectIsFocusedAsState()
    val hovered by interactions.collectIsHoveredAsState()
    var press by remember { mutableStateOf<PressInteraction.Press?>(null) }
    LaunchedEffect(interactions) {
        // Release can arrive in the same frame as Press. Only cancellation stops a pulse early.
        interactions.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> press = event
                is PressInteraction.Cancel -> if (event.press === press) press = null
            }
        }
    }

    val inset = 4.dp
    val bounds = modifier.padding(horizontal = inset)
    if (focused || hovered) Spacer(bounds.background(colors.chip))
    val current = press ?: return
    val reduced = rememberReducedMotion()
    val progress = remember(current) { Animatable(0f) }
    LaunchedEffect(current, reduced) {
        if (reduced) {
            delay(Tokens.PressDurationMs.toLong())
        } else {
            progress.animateTo(1f, tween(300, easing = LinearEasing))
        }
        if (press === current) press = null
    }

    val origin = current.pressPosition
    val tint = colors.text
    val brush = remember(tint) {
        Brush.radialGradient(
            0f to tint.copy(alpha = 0.16f),
            0.65f to tint.copy(alpha = 0.12f),
            1f to tint.copy(alpha = 0f),
        )
    }
    Spacer(
        bounds
            .clipToBounds()
            // Keep the wave circular even on short rows. Clip only its visible area.
            .wrapContentSize(
                align = if (origin.isSpecified) AbsoluteAlignment.TopLeft else Alignment.Center,
                unbounded = true,
            )
            .size(280.dp)
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                if (origin.isSpecified) {
                    translationX = origin.x - inset.toPx() - size.width / 2f
                    translationY = origin.y - size.height / 2f
                }
                val remaining = 1f - progress.value
                // Expand from 9% to full radius with a quadratic ease-out.
                val scale = if (reduced) 0.3f else 1f - 0.91f * remaining * remaining
                scaleX = scale
                scaleY = scale
                alpha = remaining
            }
            .background(brush),
    )
}

/** The prototype's `.row-icon`: a 34dp chip square with an 18dp glyph. */
@Composable
internal fun RowIcon(icon: ImageVector) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(colors.chip),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.text,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** The prototype's `.row-tail`: 14sp, green when ok, orange when a warning, with an optional icon. */
@Composable
internal fun RowTail(
    text: String,
    tone: TailTone = TailTone.Muted,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = LocalAppColors.current
    val color = when (tone) {
        TailTone.Muted -> colors.muted
        TailTone.Ok -> colors.green
        TailTone.Warn -> colors.orange
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (text.isNotEmpty()) {
            Text(
                text = text,
                color = color,
                fontSize = 14.sp,
                fontWeight = if (tone == TailTone.Muted) FontWeight.Normal else FontWeight(560),
            )
        }
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

/** Color role of a row tail. */
internal enum class TailTone { Muted, Ok, Warn }

/** The prototype's `.field`: a 13sp muted label above a 44dp rounded input. */
@Composable
internal fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = LocalAppColors.current.muted,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight(560),
    )
}

/** 48dp hairline box used by the custom endpoint inputs and the key field. */
internal val FieldShape = RoundedCornerShape(13.dp)

/** Height of the custom endpoint inputs (`.field input`). */
internal val FieldHeight = 44.dp

/** 8dp gap between the two inline action buttons. */
internal val InlineActionGap = 8.dp

/** 48dp monospace key box height (`.key-field`). */
internal val KeyFieldHeight = 48.dp
