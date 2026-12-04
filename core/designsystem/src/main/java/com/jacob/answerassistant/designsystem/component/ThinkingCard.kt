package com.jacob.answerassistant.designsystem.component

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jacob.answerassistant.designsystem.R
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import kotlinx.coroutines.delay

/** Test tag of the folded thinking header. */
const val THINKING_HEADER_TAG = "thinking_header"

/**
 * Folded thinking area shared by the floating panel and the detail screen (Spec §9/§10.3),
 * matching the prototype's `.thinking`: an accent spark glyph, a 15sp title, right-aligned
 * meta text and a chevron that flips when the trace opens.
 *
 * While streaming it shows 「思考中」 with elapsed seconds and character count, switching to
 * 「仍在思考」 after 8 seconds. A finished answer shows 「思考过程」 and the count. The reasoning
 * text itself only enters the layout when expanded, and is capped so a long trace cannot take
 * over the panel.
 *
 * The caller supplies the card chrome (the detail page uses a glass card, the panel a hairline
 * box), so this composable only lays out the header and the optional body.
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

    val colors = LocalAppColors.current
    val reducedMotion = rememberReducedMotion()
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
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(CHEVRON_ROTATE_MS),
        label = "thinkingChevron",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics(mergeDescendants = true) {}
                .testTag(THINKING_HEADER_TAG),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AnswerIcons.Spark,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(9.dp))
            Text(
                text = title,
                color = colors.text,
                fontSize = 15.sp,
                fontWeight = FontWeight(620),
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (details.isNotEmpty()) {
                Text(
                    text = details,
                    color = colors.muted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Icon(
                imageVector = AnswerIcons.ChevronDown,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(14.dp)
                    .rotate(chevronRotation),
            )
        }
        if (expanded && reasoning.isNotBlank()) {
            Text(
                text = reasoning,
                color = colors.muted,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 10.dp),
            )
        }
    }
}

/** The prototype's `transition: transform .2s` on the thinking chevron. */
private const val CHEVRON_ROTATE_MS = 200
