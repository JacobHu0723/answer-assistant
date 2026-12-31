package com.jacob.answerassistant.ui.launch

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.AppDialog
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.CircleIconButton
import com.jacob.answerassistant.designsystem.component.DialogActionButton
import com.jacob.answerassistant.designsystem.component.GlassCard
import com.jacob.answerassistant.designsystem.component.PageTitle
import com.jacob.answerassistant.designsystem.component.ScreenEnter
import com.jacob.answerassistant.designsystem.component.SectionTitle
import com.jacob.answerassistant.designsystem.component.StatusDot
import com.jacob.answerassistant.designsystem.component.TabBarSpacer
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.permission.PermissionStatus

/** Test tag of the capture status card. */
const val LAUNCH_STATUS_CARD_TAG = "launch_status_card"

/** Test tag of the primary run button (start or exit depending on the capture state). */
const val LAUNCH_RUN_TAG = "launch_run"

/** Test tag of the permission strip that opens the settings tab. */
const val LAUNCH_PERMISSION_STRIP_TAG = "launch_permission_strip"

/** Test tag of the album import button. */
const val LAUNCH_IMPORT_TAG = "launch_import"

const val LAUNCH_CAMERA_TAG = "launch_camera"

/**
 * Launch screen, ported from the prototype's `#screen-launch`: brand row, two-line hero title,
 * a live status card, the dual-state run button (start / exit), camera, album import, a permission strip
 * that leads to the settings tab, and the capture tips card.
 *
 * A denied permission shows an inline error with a retry action. The run button never starts a
 * second capture while one is running; it stops the running one instead (spec §12.1). Album
 * import opens the system photo picker directly; its failures surface in the same inline slot
 * with their own action.
 */
@Composable
fun LaunchImportScreen(
    isCapturing: Boolean = false,
    error: LaunchError? = null,
    albumError: AlbumImportError? = null,
    isImporting: Boolean = false,
    permissionStatus: PermissionStatus = GRANTED_PERMISSIONS,
    onStartCapture: () -> Unit = {},
    onRetry: () -> Unit = {},
    onExit: () -> Unit = {},
    onImportAlbum: () -> Unit = {},
    onOpenCamera: () -> Unit = {},
    onAlbumErrorAction: (AlbumImportAction) -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onRefreshPermissions: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val height = LocalConfiguration.current.screenHeightDp
    val showTipsInline = height >= 790 && LocalDensity.current.fontScale <= 1.15f
    var showTips by rememberSaveable { mutableStateOf(false) }

    // Returning from a system permission page must show the new grant without a restart (I10).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshPermissions() }

    if (showTips) {
        AppDialog(
            title = stringResource(R.string.launch_tips_title),
            headerIcon = AnswerIcons.Info,
            onDismiss = { showTips = false },
            actions = {
                DialogActionButton(
                    text = stringResource(R.string.settings_about_close),
                    onClick = { showTips = false },
                    tone = ButtonTone.Primary,
                )
            },
        ) {
            Text(
                stringResource(R.string.launch_tips_body),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                color = LocalAppColors.current.muted,
                textAlign = TextAlign.Center,
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
        }
    }
    ScreenEnter(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = Tokens.PageHorizontalPadding)
                .padding(top = 8.dp),
        ) {
            BrandRow(showTipsIcon = !showTipsInline) { showTips = true }
            if (height >= 675) {
                Spacer(Modifier.height(18.dp))
                PageTitle(stringResource(R.string.launch_hero_title))
            }
            Spacer(Modifier.height(16.dp))
            StatusCard(isCapturing = isCapturing)
            Spacer(Modifier.height(16.dp))
            RunButton(
                isCapturing = isCapturing,
                isImporting = isImporting,
                onStartCapture = onStartCapture,
                onExit = onExit,
            )
            Spacer(Modifier.height(10.dp))
            AppButton(
                text = stringResource(R.string.camera_title),
                onClick = onOpenCamera,
                enabled = !isImporting,
                modifier = Modifier.fillMaxWidth().testTag(LAUNCH_CAMERA_TAG),
                tone = ButtonTone.Secondary,
                icon = AnswerIcons.Camera,
            )
            Spacer(Modifier.height(10.dp))
            AppButton(
                text = stringResource(
                    if (isImporting) R.string.launch_importing else R.string.launch_import_album,
                ),
                onClick = onImportAlbum,
                enabled = !isImporting,
                modifier = Modifier.fillMaxWidth().testTag(LAUNCH_IMPORT_TAG),
                tone = ButtonTone.Secondary,
                icon = AnswerIcons.Image,
            )
            if (error != null) {
                ErrorRow(
                    messageRes = error.messageRes,
                    actionLabelRes = R.string.launch_retry,
                    onAction = onRetry,
                    actionEnabled = !isImporting,
                )
            } else if (albumError != null) {
                ErrorRow(
                    messageRes = albumError.messageRes,
                    actionLabelRes = albumError.actionLabelRes,
                    onAction = { onAlbumErrorAction(albumError.action) },
                    actionEnabled = !isImporting,
                )
            }
            Spacer(Modifier.height(14.dp))
            PermissionStrip(status = permissionStatus, onClick = onOpenPermissions)
            if (showTipsInline) {
                SectionTitle(stringResource(R.string.launch_tips_title))
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.launch_tips_body),
                        modifier = Modifier.padding(16.dp),
                        color = LocalAppColors.current.muted,
                        fontSize = 14.sp,
                        lineHeight = 23.sp,
                    )
                }
            }
            TabBarSpacer()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Default used when a caller (or a preview/test) has no permission reader. */
internal val GRANTED_PERMISSIONS = PermissionStatus(
    overlayGranted = true,
    notificationsEnabled = true,
    batteryOptimizationIgnored = true,
)

/** A small iridescent mark carries the mesh colors without adding a dark tile to the header. */
private fun Modifier.brandGlass(): Modifier = clip(CircleShape).drawWithCache {
    val diameter = size.minDimension
    val sky = Brush.linearGradient(
        0f to Color(0xFFE4FFFB),
        0.36f to Color(0xFFB3CEFB),
        0.58f to Color(0xFFFBD8F1),
        0.82f to Color(0xFFCDC8FE),
        1f to Color(0xFFB1EEFB),
        start = Offset(diameter * 0.26f, 0f),
        end = Offset(diameter * 0.74f, diameter),
    )
    val light = Brush.radialGradient(
        listOf(Color.White.copy(alpha = 0.80f), Color.Transparent),
        center = Offset(diameter * 0.30f, diameter * 0.16f),
        radius = diameter * 0.41f,
    )
    onDrawBehind {
        drawCircle(sky)
        drawCircle(light)
    }
}

@Composable
private fun BrandRow(showTipsIcon: Boolean, onTips: () -> Unit) {
    val colors = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .size(44.dp)
                .brandGlass(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AnswerIcons.Scan,
                contentDescription = null,
                tint = Color(0xFF36344E),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = stringResource(R.string.app_name),
            modifier = Modifier.weight(1f),
            color = colors.text,
            fontSize = 20.sp,
            fontWeight = FontWeight(620),
        )
        if (showTipsIcon) {
            CircleIconButton(AnswerIcons.Info, stringResource(R.string.launch_tips_title), onTips)
        }
    }
}

@Composable
private fun StatusCard(isCapturing: Boolean) {
    val colors = LocalAppColors.current
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(LAUNCH_STATUS_CARD_TAG),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(live = isCapturing)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(
                        if (isCapturing) R.string.launch_status_title else R.string.launch_status_idle_title,
                    ),
                    color = colors.text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight(640),
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(
                        if (isCapturing) R.string.launch_status_body else R.string.launch_status_idle_body,
                    ),
                    color = colors.muted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

/** The run button: primary 开始识屏, or secondary 退出识屏 while the capture is live. */
@Composable
private fun RunButton(
    isCapturing: Boolean,
    isImporting: Boolean,
    onStartCapture: () -> Unit,
    onExit: () -> Unit,
) {
    if (isCapturing) {
        AppButton(
            text = stringResource(R.string.launch_exit),
            onClick = onExit,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LAUNCH_RUN_TAG),
            tone = ButtonTone.Secondary,
            icon = AnswerIcons.Close,
        )
    } else {
        AppButton(
            text = stringResource(R.string.launch_start_screen),
            onClick = onStartCapture,
            enabled = !isImporting,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(LAUNCH_RUN_TAG),
            icon = AnswerIcons.Scan,
        )
    }
}

@Composable
private fun ErrorRow(
    @StringRes messageRes: Int,
    @StringRes actionLabelRes: Int,
    onAction: () -> Unit,
    actionEnabled: Boolean = true,
) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = AnswerIcons.Warn,
            contentDescription = null,
            tint = colors.red,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(messageRes),
            modifier = Modifier.weight(1f),
            color = colors.red,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
        )
        Text(
            text = stringResource(actionLabelRes),
            modifier = Modifier
                .clickable(enabled = actionEnabled, role = Role.Button, onClick = onAction)
                .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            color = if (actionEnabled) colors.accent else colors.muted,
            fontSize = 13.5.sp,
            fontWeight = FontWeight(600),
        )
    }
}

@Composable
private fun PermissionStrip(status: PermissionStatus, onClick: () -> Unit) {
    val colors = LocalAppColors.current
    val permissions = listOf(
        stringResource(R.string.launch_permission_overlay) to status.overlayGranted,
        stringResource(R.string.launch_permission_notifications) to status.notificationsEnabled,
        stringResource(R.string.launch_permission_battery) to status.batteryOptimizationIgnored,
    )
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .testTag(LAUNCH_PERMISSION_STRIP_TAG)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            // Keep room for the longest label and the chevron, even with larger system text.
            val compact = maxWidth < 170.dp + 150.dp * LocalDensity.current.fontScale
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!compact) {
                    Text(
                        text = stringResource(R.string.launch_permission_label),
                        color = colors.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight(560),
                    )
                }
                permissions.forEach { (label, granted) ->
                    if (compact) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PermissionStatusIcon(granted, Modifier.size(17.dp))
                            PermissionLabel(label)
                        }
                    } else {
                        PermissionChip(label, granted)
                    }
                }
                if (!compact) Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = AnswerIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun PermissionChip(label: String, granted: Boolean) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.chip)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        PermissionStatusIcon(granted, Modifier.size(13.dp))
        PermissionLabel(label)
    }
}

@Composable
private fun PermissionStatusIcon(granted: Boolean, modifier: Modifier) {
    val colors = LocalAppColors.current
    Icon(
        imageVector = if (granted) AnswerIcons.Check else AnswerIcons.Warn,
        contentDescription = if (granted) "已授予" else "待设置",
        tint = if (granted) colors.green else colors.orange,
        modifier = modifier,
    )
}

@Composable
private fun PermissionLabel(label: String) {
    Text(
        text = label,
        modifier = Modifier.width(IntrinsicSize.Max),
        color = LocalAppColors.current.text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight(560),
        textAlign = TextAlign.Center,
    )
}
