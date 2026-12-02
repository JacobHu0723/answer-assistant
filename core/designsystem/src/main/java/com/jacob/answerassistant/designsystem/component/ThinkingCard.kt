package com.jacob.answerassistant.designsystem.component

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.R
import kotlinx.coroutines.delay

/** Test tag of the folded thinking header. */
const val THINKING_HEADER_TAG = "thinking_header"

/**
 * Folded thinking area shared by the floating panel and the detail screen (Spec §9/§10.3).
 *
 * While streaming it shows 「思考中」 with elapsed seconds and character count, switching to
 * 「仍在思考」 after 8 seconds. A finished answer shows 「思考过程」 and the count. The reasoning
 * text itself only enters the layout when expanded, and is capped so a long trace cannot take
 * over the panel.
 *
 * @param showBeforeReasoning show the waiting header while the answer is still empty and the
 *   provider has not emitted reasoning yet. Callers pass false once answer text is visible.
 */
@Composable
fun ThinkingCard(
    reasoning: String,
    streaming: Boolean,
    modifier: Modifier = Modifier,
    showBeforeReasoning: Boolean = false,
) {
    if (!streaming && reasoning.isBlank()) return
    if (reasoning.isBlank() && !showBeforeReasoning) return

    var expanded by rememberSaveable { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(streaming) {
        if (!streaming) return@LaunchedEffect
        elapsedSeconds = 0
        val startedAt = SystemClock.elapsedRealtime()
        while (true) {
            elapsedSeconds = ((SystemClock.elapsedRealtime() - startedAt) / 1_000).toInt()
            delay(1_000)
        }
    }

    val header = thinkingHeader(streaming, elapsedSeconds, reasoning)
    val title = stringResource(
        when (header.title) {
            ThinkingTitle.THINKING -> R.string.thinking_state_thinking
            ThinkingTitle.STILL_THINKING -> R.string.thinking_state_still
            ThinkingTitle.DONE -> R.string.thinking_state_done
        },
    )
    val details = buildList {
        header.elapsedSeconds?.let { add(stringResource(R.string.thinking_elapsed, it)) }
        if (header.charCount > 0) add(stringResource(R.string.thinking_chars, header.charCount))
    }.joinToString(" · ")

    Column(modifier = modifier.fillMaxWidth()) {
        TextButton(
            onClick = { expanded = !expanded },
            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
            modifier = Modifier.testTag(THINKING_HEADER_TAG),
        ) {
            Icon(
                imageVector = if (expanded) {
                    Icons.Filled.KeyboardArrowUp
                } else {
                    Icons.Filled.KeyboardArrowDown
                },
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (details.isNotEmpty()) {
                Row(modifier = Modifier.padding(start = 4.dp)) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (expanded && reasoning.isNotBlank()) {
            Text(
                text = reasoning,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 4.dp, bottom = 8.dp),
            )
        }
    }
}
