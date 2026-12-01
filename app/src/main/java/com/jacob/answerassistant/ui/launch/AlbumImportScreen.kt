package com.jacob.answerassistant.ui.launch

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.PrimaryButton

/** Test tag of the pick/change-image button. */
const val ALBUM_PICK_TAG = "album_pick"

/** Test tag of the picked-image preview. */
const val ALBUM_PREVIEW_TAG = "album_preview"

/** Test tag of the submit button. */
const val ALBUM_SUBMIT_TAG = "album_submit"

/**
 * Album import screen (R61, R62): pick one image, preview it, and start the answer. Errors are
 * inline with a retry action; the submit button is disabled while a request is in flight.
 */
@Composable
fun AlbumImportScreen(
    previewUri: Uri?,
    isSubmitting: Boolean,
    @StringRes error: Int?,
    onPick: () -> Unit,
    onSubmit: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.detail_back),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.album_title),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        Spacer(Modifier.height(16.dp))

        val previewModifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))

        if (previewUri == null) {
            Box(
                modifier = previewModifier,
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.album_empty_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            AsyncImage(
                model = previewUri,
                contentDescription = stringResource(R.string.album_preview_description),
                contentScale = ContentScale.Fit,
                modifier = previewModifier.testTag(ALBUM_PREVIEW_TAG),
            )
        }

        Spacer(Modifier.height(16.dp))

        if (error != null) {
            Text(
                text = stringResource(error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = onRetry,
                enabled = !isSubmitting,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text(stringResource(R.string.launch_retry))
            }
            Spacer(Modifier.height(8.dp))
        }

        if (isSubmitting) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(bottom = 12.dp),
            )
        }

        if (previewUri == null) {
            PrimaryButton(
                text = stringResource(R.string.album_pick),
                onClick = onPick,
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ALBUM_PICK_TAG),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onPick,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ALBUM_PICK_TAG),
                ) {
                    Text(stringResource(R.string.album_change))
                }
                PrimaryButton(
                    text = stringResource(R.string.album_submit),
                    onClick = onSubmit,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(ALBUM_SUBMIT_TAG),
                )
            }
        }
    }
}
