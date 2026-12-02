package com.jacob.answerassistant.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.designsystem.component.PrimaryButton
import com.jacob.answerassistant.ui.ReportTabBarScrolling
import java.io.File
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** Test tag for the empty-state action that jumps to the launch tab. */
const val HISTORY_GO_CAPTURE_TAG = "history_go_capture"

/** Test tag for the search field. */
const val HISTORY_SEARCH_TAG = "history_search"

/** Test tag of one swipe-able history card. */
fun historyCardTag(sessionId: String): String = "history_card_$sessionId"

/**
 * History tab (R46): search field, newest-first cards grouped by date with screenshot thumbnail,
 * time and the answer's first line, left-swipe delete, and an empty state that leads straight to
 * capture.
 *
 * Stateless so instrumented tests can render it with sample data. [now] is injectable so the
 * date sections stay deterministic in tests.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    sessions: List<SessionEntity>,
    query: String = "",
    onSearch: (String) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onOpen: (String) -> Unit = {},
    onGoCapture: () -> Unit = {},
    modifier: Modifier = Modifier,
    now: Long? = null,
) {
    // Resolve the default once so `remember` is not invalidated on every recomposition; tests can
    // still inject a fixed clock (T18 final review G8).
    val currentNow = remember(now) { now ?: System.currentTimeMillis() }
    // Hoisted so the tab bar can follow scrolling (R68).
    val listState = rememberLazyListState()
    ReportTabBarScrolling { listState.isScrollInProgress }
    val todayLabel = stringResource(R.string.history_group_today)
    val yesterdayLabel = stringResource(R.string.history_group_yesterday)
    // Search results arrive already filtered; grouping applies to whatever list is shown.
    val groups = remember(sessions, currentNow, todayLabel, yesterdayLabel) {
        groupSessionsByDate(
            sessions = sessions,
            now = currentNow,
            zone = ZoneId.systemDefault(),
            todayLabel = todayLabel,
            yesterdayLabel = yesterdayLabel,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onSearch,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .testTag(HISTORY_SEARCH_TAG),
            placeholder = { Text(stringResource(R.string.history_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onSearch("") }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.history_search_clear),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )

        if (sessions.isEmpty()) {
            EmptyHistory(
                searching = query.isNotBlank(),
                onGoCapture = onGoCapture,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    top = 12.dp,
                    bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                groups.forEach { group ->
                    item(key = "date_${group.label}") {
                        DateHeader(group.label)
                    }
                    items(group.sessions, key = { it.id }) { session ->
                        SwipeableHistoryCard(
                            session = session,
                            onOpen = { onOpen(session.id) },
                            onDelete = { onDelete(session.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DateHeader(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableHistoryCard(
    session: SessionEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
            }
            // Keep the row until the store emits the updated list.
            false
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Hidden while settled so the translucent card cannot reveal it; shown as
                    // soon as a horizontal drag starts. Draw-phase only, layout untouched.
                    .graphicsLayer { alpha = swipeDeleteBackgroundAlpha(dismissState.dismissDirection) }
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = stringResource(R.string.history_delete),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        HistoryCard(session = session, onClick = onOpen)
    }
}

@Composable
private fun HistoryCard(session: SessionEntity, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(historyCardTag(session.id)),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = remember(session.imagePath) { File(session.imagePath) },
                contentDescription = stringResource(R.string.history_open),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.title.ifBlank { stringResource(R.string.history_no_answer) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = remember(session.updatedAt) { formatTime(session.updatedAt) },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyHistory(
    searching: Boolean,
    onGoCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (searching) {
            Text(
                text = stringResource(R.string.history_no_results),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        } else {
            Text(
                text = stringResource(R.string.history_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.history_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            PrimaryButton(
                text = stringResource(R.string.history_empty_action),
                onClick = onGoCapture,
                modifier = Modifier.testTag(HISTORY_GO_CAPTURE_TAG),
            )
        }
    }
}

/**
 * Alpha of the swipe-delete background: hidden while the row is settled, shown as soon as a
 * horizontal drag begins. Keyed on the dismiss direction rather than `progress`, whose resting
 * value is NaN/1 in Material3 1.3.1 (unset anchored offset) and would render the red background
 * through the translucent card at rest. Keeps the card's glass look intact (T18g).
 */
internal fun swipeDeleteBackgroundAlpha(direction: SwipeToDismissBoxValue): Float =
    if (direction == SwipeToDismissBoxValue.Settled) 0f else 1f

private fun formatTime(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}
