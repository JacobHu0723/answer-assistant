package com.jacob.answerassistant.ui.launch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.R

/**
 * Launch screen: start screen capture, or import from the album. A denied capture permission
 * shows an inline error with a retry action; the start button is disabled while capturing.
 */
@Composable
fun LaunchImportScreen(
    isCapturing: Boolean = false,
    error: LaunchError? = null,
    onStartCapture: () -> Unit = {},
    onRetry: () -> Unit = {},
    onImportAlbum: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
        )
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
    }
}
