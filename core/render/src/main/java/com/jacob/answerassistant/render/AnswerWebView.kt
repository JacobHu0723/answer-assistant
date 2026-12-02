package com.jacob.answerassistant.render

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Document state rendered by [AnswerWebView]. */
data class AnswerRenderState(
    val markdown: String,
    val dark: Boolean,
)

/**
 * Renders Markdown and KaTeX math in a WebView backed by the offline page in
 * `assets/render/`. The view owns a [RenderBridge] for the lifetime of the
 * underlying WebView.
 *
 * @param onContentHeight receives the rendered content height in CSS px (equal to dp in this
 *   WebView) whenever the page's content size changes. Null keeps the height bridge unregistered,
 *   which is what the overlay uses.
 * @param followOutput enables streaming auto-follow and the explicit 跟随 button shown after the
 *   user scrolls up. Only the floating panel (whose WebView scrolls internally) uses it.
 */
@Composable
fun AnswerWebView(
    state: AnswerRenderState,
    modifier: Modifier = Modifier,
    onContentHeight: ((Int) -> Unit)? = null,
    followOutput: Boolean = false,
    followLabel: String? = null,
) {
    val resolvedFollowLabel = followLabel ?: stringResource(R.string.render_follow)
    val holder = remember { RenderHolder() }
    // The factory runs once; read the current callback at invocation time so recomposed
    // lambdas are never stale.
    val currentOnContentHeight by rememberUpdatedState(onContentHeight)
    val currentFollowOutput by rememberUpdatedState(followOutput)
    var following by remember { mutableStateOf(true) }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag(ANSWER_WEBVIEW_TAG),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    isVerticalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    setBackgroundColor(backgroundFor(state.dark))
                    val bridge = RenderBridge(
                        webView = this,
                        onContentHeight = if (onContentHeight != null) {
                            { px -> currentOnContentHeight?.invoke(px) }
                        } else {
                            null
                        },
                        onFollowState = if (followOutput) {
                            { value -> following = value }
                        } else {
                            null
                        },
                        // The page posts to the main thread before invoking this, so the
                        // clipboard write follows the copyAll pattern safely.
                        onCopyCode = { text -> copyTextToClipboard(context, text) },
                    )
                    bridge.setDocument(state.markdown, follow = followOutput)
                    bridge.setDark(state.dark)
                    holder.bridge = bridge
                    holder.markdown = state.markdown
                    holder.dark = state.dark
                }
            },
            update = { webView ->
                val bridge = holder.bridge ?: return@AndroidView
                if (state.markdown != holder.markdown) {
                    val delta = markdownAppendDelta(holder.markdown, state.markdown)
                    holder.markdown = state.markdown
                    if (delta != null) {
                        // Streaming appends land in the bridge's 100 ms batch; a replacement
                        // (new session, regenerate, history) re-renders from scratch.
                        bridge.appendChunk(delta)
                    } else {
                        bridge.setDocument(state.markdown, follow = currentFollowOutput)
                    }
                }
                if (state.dark != holder.dark) {
                    holder.dark = state.dark
                    webView.setBackgroundColor(backgroundFor(state.dark))
                    bridge.setDark(state.dark)
                }
            },
            onRelease = { webView ->
                holder.bridge?.release()
                holder.bridge = null
                webView.stopLoading()
                webView.destroy()
            },
        )

        AnimatedVisibility(
            visible = followOutput && !following,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
            enter = fadeIn(tween(FADE_IN_MS)),
            exit = fadeOut(tween(FADE_OUT_MS)),
        ) {
            Surface(
                onClick = {
                    holder.bridge?.scrollToBottom()
                    // The page reports the real state after the programmatic scroll; setting it
                    // here avoids a frame of the button still being visible.
                    following = true
                },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 4.dp,
                modifier = Modifier.testTag(FOLLOW_BUTTON_TAG),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = resolvedFollowLabel,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

/** Test tag for the explicit follow control. */
const val FOLLOW_BUTTON_TAG = "answer_follow"

private const val FADE_IN_MS = 180
private const val FADE_OUT_MS = 120

/** Test tag exposed on the WebView host node. */
const val ANSWER_WEBVIEW_TAG = "answer_webview"

private class RenderHolder {
    var bridge: RenderBridge? = null
    var markdown: String = ""
    var dark: Boolean = false
}

private fun backgroundFor(dark: Boolean): Int =
    if (dark) Color.rgb(0x11, 0x11, 0x14) else Color.WHITE

/** Copies a code block's text; the same label as the copy-all action. */
private fun copyTextToClipboard(context: Context, text: String) {
    // An empty block has nothing to copy; don't replace the clipboard with a blank clip (G7).
    if (text.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(CODE_CLIP_LABEL, text))
}

private const val CODE_CLIP_LABEL = "answer"
