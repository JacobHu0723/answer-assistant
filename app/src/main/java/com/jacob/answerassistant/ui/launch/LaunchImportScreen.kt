package com.jacob.answerassistant.ui.launch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.ui.ReportTabBarScrolling
import java.io.File

/** Test tag of the recent-session card (R48). */
const val LAUNCH_RECENT_CARD_TAG = "launch_recent_card"

/** Test tags for the in-progress capture status card. */
const val LAUNCH_STATUS_CARD_TAG = "launch_status_card"
const val LAUNCH_EXIT_TAG = "launch_exit"

/** Test tags for the Android 15 whole-screen guidance dialog. */
const val LAUNCH_FULLSCREEN_HINT_TAG = "launch_fullscreen_hint"
const val LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG = "launch_fullscreen_hint_confirm"
const val LAUNCH_FULLSCREEN_HINT_CANCEL_TAG = "launch_fullscreen_hint_cancel"

/**
 * Launch screen: start screen capture, or import from the album. A denied capture permission
 * shows an inline error with a retry action; the start button is disabled while capturing.
 * The most recent session is offered as a card that opens its detail screen (R48).
 */
@Composable
fun LaunchImportScreen(
    isCapturing: Boolean = false,
    error: LaunchError? = null,
    recentSession: SessionEntity? = null,
    showFullScreenHint: Boolean = false,
    onStartCapture: () -> Unit = {},
    onRetry: () -> Unit = {},
    onImportAlbum: () -> Unit = {},
    onOpenRecent: (String) -> Unit = {},
    onExit: () -> Unit = {},
    onConfirmFullScreenHint: () -> Unit = {},
    onDismissFullScreenHint: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    ReportTabBarScrolling { scrollState.isScrollInProgress }

    if (showFullScreenHint) {
        FullScreenHintDialog(
            onConfirm = onConfirmFullScreenHint,
            onDismiss = onDismissFullScreenHint,
        )
    }

    // Scrolls when the content is taller than the screen but stays vertically centered when it
    // fits, so small screens can reach the CTA without changing the normal layout (R68).
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val minContentHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .heightIn(min = minContentHeight)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
            )
            if (isCapturing) {
                // The card replaces the disabled CTA's explanation: exit is reachable here too,
                // not only from the floating pill (spec §12.1).
                Spacer(Modifier.height(20.dp))
                CaptureStatusCard(onExit = onExit)
            }
            Spacer(Modifier.height(32.dp))
            Button(
                onClick = onStartCapture,
                enabled = !isCapturing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.launch_start_screen))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onImportAlbum,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.launch_import_album))
            }
            if (error != null) {
                Spacer(Modifier.height(20.dp))
                Text(
                    text = stringResource(error.messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.launch_retry))
                }
            }
            if (recentSession != null) {
                Spacer(Modifier.height(28.dp))
                RecentSessionCard(
                    session = recentSession,
                    onClick = { onOpenRecent(recentSession.id) },
                )
            }
        }
    }
}

@Composable
private fun CaptureStatusCard(onExit: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(LAUNCH_STATUS_CARD_TAG),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = stringResource(R.string.launch_status_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.launch_status_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onExit,
                modifier = Modifier.testTag(LAUNCH_EXIT_TAG),
            ) {
                Text(stringResource(R.string.launch_exit))
            }
        }
    }
}

@Composable
private fun FullScreenHintDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(LAUNCH_FULLSCREEN_HINT_TAG),
        title = { Text(stringResource(R.string.launch_fullscreen_hint_title)) },
        text = {
            // Plain, full-size body: the whole-screen choice is the point of this dialog.
            Text(
                text = stringResource(R.string.launch_fullscreen_hint_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag(LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG),
            ) {
                Text(stringResource(R.string.launch_fullscreen_hint_confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(LAUNCH_FULLSCREEN_HINT_CANCEL_TAG),
            ) {
                Text(stringResource(R.string.launch_fullscreen_hint_cancel))
            }
        },
    )
}

@Composable
private fun RecentSessionCard(session: SessionEntity, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(LAUNCH_RECENT_CARD_TAG),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = remember(session.imagePath) { File(session.imagePath) },
                contentDescription = stringResource(R.string.launch_recent_open),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.recent_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = session.title.ifBlank { stringResource(R.string.detail_title_placeholder) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
