package com.jacob.answerassistant.ui.history

import android.text.format.Formatter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.designsystem.component.AppButton
import com.jacob.answerassistant.designsystem.component.AppDialog
import com.jacob.answerassistant.designsystem.component.ButtonTone
import com.jacob.answerassistant.designsystem.component.CircleIconButton
import com.jacob.answerassistant.designsystem.component.DialogActionButton
import com.jacob.answerassistant.designsystem.component.PageTitle
import com.jacob.answerassistant.designsystem.component.ScreenEnter
import com.jacob.answerassistant.designsystem.component.SolidCard
import com.jacob.answerassistant.designsystem.component.TabBarSpacer
import com.jacob.answerassistant.designsystem.component.insetSurface
import com.jacob.answerassistant.designsystem.component.raisedSurface
import com.jacob.answerassistant.designsystem.component.surfaceShadow
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.MathFontFamily
import com.jacob.answerassistant.designsystem.theme.Tokens
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Test tag for the empty-state action that jumps to the launch tab. */
const val HISTORY_GO_CAPTURE_TAG = "history_go_capture"

/** Test tag for the search field. */
const val HISTORY_SEARCH_TAG = "history_search"

/** Test tag of the header button that opens the clear-all confirmation. */
const val HISTORY_CLEAR_TAG = "history_clear"

/** Test tag of the clear-all confirmation dialog. */
const val HISTORY_CLEAR_DIALOG_TAG = "history_clear_dialog"

/** Test tag of one swipe-able history card. */
fun historyCardTag(sessionId: String): String = "history_card_$sessionId"

/** Test tag of the delete action revealed by a left swipe. */
fun historyDeleteTag(sessionId: String): String = "history_delete_$sessionId"

/** Width of the revealed delete action, and the full swipe distance (`.swipe-delete` 92px). */
private val SwipeDeleteWidth = 92.dp

/** Swipe distance past which the row stays open on release (`dx < -46`). */
private val SwipeOpenThreshold = 46.dp

private val SearchListGap = 12.dp

/**
 * History tab, ported from the prototype's `#screen-history`: a 32sp title with a 44dp clear
 * button, a 48dp search field, date groups (今天 / 昨天 / date), and cards with a gradient
 * thumbnail and the question's math glyph. A left swipe reveals a 92dp delete action; releasing
 * past 46dp keeps it open. The empty state leads straight to capture.
 *
 * Stateless so instrumented tests can render it with sample data. [now] is injectable so the
 * date sections stay deterministic in tests.
 */
@Composable
fun HistoryScreen(
    sessions: List<SessionEntity>,
    query: String = "",
    onSearch: (String) -> Unit = {},
    onDelete: (String) -> Unit = {},
    onOpen: (String) -> Unit = {},
    onGoCapture: () -> Unit = {},
    usage: HistoryUsage = HistoryUsage(0, 0),
    isClearing: Boolean = false,
    clearFailed: Boolean = false,
    onClearAll: () -> Unit = {},
    onRefreshUsage: () -> Unit = {},
    modifier: Modifier = Modifier,
    now: Long? = null,
) {
    // Resolve the default once so `remember` is not invalidated on every recomposition; tests can
    // still inject a fixed clock (T18 final review G8).
    val currentNow = remember(now) { now ?: System.currentTimeMillis() }
    val listState = rememberLazyListState()
    val todayLabel = stringResource(R.string.history_group_today)
    val yesterdayLabel = stringResource(R.string.history_group_yesterday)
    var showClearDialog by remember { mutableStateOf(false) }

    // The screenshot size changes while the tab is off screen; re-measure on return.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { onRefreshUsage() }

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

    if (showClearDialog) {
        ClearHistoryDialog(
            usage = usage,
            isClearing = isClearing,
            failed = clearFailed,
            onDismiss = { showClearDialog = false },
            onConfirm = {
                onClearAll()
                showClearDialog = false
            },
        )
    }

    ScreenEnter(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Tokens.PageHorizontalPadding, end = 14.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PageTitle(stringResource(R.string.history_title))
                Spacer(Modifier.weight(1f))
                CircleIconButton(
                    icon = AnswerIcons.Trash,
                    contentDescription = stringResource(R.string.history_clear_all),
                    onClick = { showClearDialog = true },
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .testTag(HISTORY_CLEAR_TAG),
                    size = 44.dp,
                    iconSize = 21.dp,
                )
            }

            SearchField(
                query = query,
                onQueryChange = onSearch,
                modifier = Modifier
                    .padding(horizontal = Tokens.PageHorizontalPadding)
                    .padding(top = 16.dp),
            )

            if (sessions.isEmpty()) {
                EmptyHistory(
                    searching = query.isNotBlank(),
                    onGoCapture = onGoCapture,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
                TabBarSpacer()
            } else {
                // Keep the gap below the search field outside the scrollable viewport.
                Spacer(Modifier.height(SearchListGap))
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = Tokens.PageHorizontalPadding,
                        end = Tokens.PageHorizontalPadding,
                        bottom = 96.dp,
                    ),
                ) {
                    groups.forEachIndexed { index, group ->
                        item(key = "date_${group.label}") {
                            GroupLabel(group.label, isFirst = index == 0)
                        }
                        items(group.sessions, key = { it.id }) { session ->
                            SwipeableHistoryCard(
                                session = session,
                                onOpen = { onOpen(session.id) },
                                onDelete = { onDelete(session.id) },
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .insetSurface(RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(
            imageVector = AnswerIcons.Search,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(18.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.history_search_hint),
                    color = colors.muted,
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(HISTORY_SEARCH_TAG),
                singleLine = true,
                textStyle = TextStyle(color = colors.text, fontSize = 15.sp),
                cursorBrush = SolidColor(colors.accent),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = AnswerIcons.Close,
                contentDescription = stringResource(R.string.history_search_clear),
                tint = colors.muted,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(role = Role.Button) { onQueryChange("") },
            )
        }
    }
}

@Composable
private fun GroupLabel(label: String, isFirst: Boolean) {
    // The fixed gap already accounts for part of the first heading's top spacing.
    val topPadding = if (isFirst) 22.dp - SearchListGap else 22.dp
    Text(
        text = label,
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = topPadding, bottom = 9.dp),
        color = LocalAppColors.current.muted,
        fontSize = 14.sp,
        fontWeight = FontWeight(620),
    )
}

@Composable
private fun SwipeableHistoryCard(
    session: SessionEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalAppColors.current
    val scope = rememberCoroutineScope()
    val maxSwipe = with(LocalDensity.current) { SwipeDeleteWidth.toPx() }
    val openThreshold = with(LocalDensity.current) { SwipeOpenThreshold.toPx() }
    var offsetPx by remember(session.id) { mutableFloatStateOf(0f) }

    // Only the moving content and delete action are clipped. Keep the shadow on the fixed row.
    val shape = RoundedCornerShape(Tokens.CardRadius)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .surfaceShadow(shape, 5.dp, colors.shadow)
            .clip(shape),
    ) {
        // The delete action sits underneath the content and is revealed by the 92dp slide.
        //
        // `.swipe-delete` is `top: 0; bottom: 0` inside the card's `overflow: hidden`, so it is
        // exactly as tall as the row and its right corners take the card's 24dp radius. A bare
        // `fillMaxHeight()` cannot do that here: the row is wrap-content, so the incoming height
        // constraint is unbounded and the column collapses to its own content. `matchParentSize`
        // measures against the row's resolved size instead, which is the CSS behaviour.
        Box(modifier = Modifier.matchParentSize()) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(SwipeDeleteWidth)
                    .background(colors.red)
                    .clickable(role = Role.Button, onClick = onDelete)
                    .testTag(historyDeleteTag(session.id)),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = AnswerIcons.Trash,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.history_delete),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight(600),
                )
            }
        }

        Box(
            modifier = Modifier
                .offset { IntOffset(offsetPx.roundToInt(), 0) }
                .pointerInput(session.id) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            // Clamp to the prototype's [-92, 0] range while dragging.
                            offsetPx = (offsetPx + dragAmount).coerceIn(-maxSwipe, 0f)
                        },
                        onDragEnd = {
                            // Open only past the threshold; otherwise snap shut.
                            val target = if (offsetPx < -openThreshold) -maxSwipe else 0f
                            scope.launch {
                                animate(
                                    initialValue = offsetPx,
                                    targetValue = target,
                                    animationSpec = tween(
                                        Tokens.DockDurationMs,
                                        easing = Tokens.EaseOut,
                                    ),
                                ) { value, _ -> offsetPx = value }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                animate(offsetPx, 0f) { value, _ -> offsetPx = value }
                            }
                        },
                    )
                }
                .clickable(role = Role.Button) {
                    // A tap on an open row closes it first, matching the prototype's gesture.
                    if (offsetPx < 0f) {
                        scope.launch { animate(offsetPx, 0f) { value, _ -> offsetPx = value } }
                    } else {
                        onOpen()
                    }
                }
                .testTag(historyCardTag(session.id)),
        ) {
            HistoryCard(session = session)
        }
    }
}

@Composable
private fun HistoryCard(session: SessionEntity) {
    val colors = LocalAppColors.current
    SolidCard(modifier = Modifier.fillMaxWidth(), elevation = 0.dp) {
        Row(
            modifier = Modifier.padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            ThumbGlyph(session = session)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sessionHeadline(session).ifBlank {
                        stringResource(R.string.history_no_answer)
                    },
                    color = colors.text,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(620),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = remember(session.updatedAt) { formatTime(session.updatedAt) },
                    color = colors.muted,
                    fontSize = 13.sp,
                )
            }
            Icon(
                imageVector = AnswerIcons.ChevronRight,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 58dp gradient tile with the question's math glyph, replacing a real screenshot thumbnail. */
@Composable
private fun ThumbGlyph(session: SessionEntity) {
    val colors = LocalAppColors.current
    val gradient = colors.thumbs[historyThumbGradientIndex(session)]
    Box(
        modifier = Modifier
            .size(58.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(Brush.linearGradient(listOf(gradient.start, gradient.end))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = historyThumbGlyph(session),
            color = colors.text,
            fontSize = 20.sp,
            fontWeight = FontWeight(700),
            fontFamily = MathFontFamily,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyHistory(
    searching: Boolean,
    onGoCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppColors.current
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .raisedSurface(RoundedCornerShape(Tokens.CardRadius)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AnswerIcons.Search,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(
                if (searching) R.string.history_no_results else R.string.history_empty_title,
            ),
            color = colors.text,
            fontSize = 18.sp,
            fontWeight = FontWeight(650),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(
                if (searching) R.string.history_no_results_hint else R.string.history_empty_hint,
            ),
            color = colors.muted,
            fontSize = 14.sp,
            lineHeight = 21.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        AppButton(
            text = stringResource(R.string.history_empty_action),
            onClick = onGoCapture,
            modifier = Modifier.testTag(HISTORY_GO_CAPTURE_TAG),
            height = Tokens.SmallButtonHeight,
            radius = Tokens.SmallButtonRadius,
            fontSize = 14.sp,
            horizontalPadding = Tokens.SmallButtonHorizontalPadding,
        )
    }
}

@Composable
private fun ClearHistoryDialog(
    usage: HistoryUsage,
    isClearing: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val formattedBytes = remember(usage.bytes) {
        Formatter.formatShortFileSize(context, usage.bytes)
    }
    AppDialog(
        title = stringResource(R.string.history_clear_title),
        onDismiss = onDismiss,
        modifier = Modifier.testTag(HISTORY_CLEAR_DIALOG_TAG),
        actions = {
            DialogActionButton(
                text = stringResource(R.string.settings_cancel),
                onClick = onDismiss,
                enabled = !isClearing,
            )
            DialogActionButton(
                text = stringResource(R.string.history_clear_confirm),
                onClick = onConfirm,
                tone = ButtonTone.Danger,
                enabled = !isClearing,
            )
        },
    ) {
        Text(
            text = stringResource(
                R.string.history_clear_note,
                usage.sessionCount,
                formattedBytes,
            ),
            // `.dialog h2 { margin: 0 0 6px }` above, `.dialog-note { margin-bottom: 18px }` below;
            // the shared action row already contributes 16dp, so only 2dp is left here.
            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            color = colors.muted,
            fontSize = 14.sp,
            lineHeight = 22.sp,
        )
        if (failed) {
            Text(
                text = stringResource(R.string.history_clear_failed),
                modifier = Modifier.padding(top = 8.dp),
                color = colors.red,
                fontSize = 13.sp,
            )
        }
    }
}

private fun formatTime(millis: Long): String {
    if (millis <= 0L) return ""
    val pattern = if (isSameDay(millis, System.currentTimeMillis())) "HH:mm" else "MM-dd HH:mm"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(millis))
}

private fun isSameDay(a: Long, b: Long): Boolean {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(a).atZone(zone).toLocalDate() ==
        Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
}
