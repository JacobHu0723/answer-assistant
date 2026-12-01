package com.jacob.answerassistant.render

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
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
 *   WebView) whenever the page's content size changes. Null keeps the bridge unregistered, which
 *   is what the overlay uses.
 */
@Composable
fun AnswerWebView(
    state: AnswerRenderState,
    modifier: Modifier = Modifier,
    onContentHeight: ((Int) -> Unit)? = null,
) {
    val holder = remember { RenderHolder() }
    // The factory runs once; read the current callback at invocation time so recomposed
    // lambdas are never stale.
    val currentOnContentHeight by rememberUpdatedState(onContentHeight)

    AndroidView(
        modifier = modifier.testTag(ANSWER_WEBVIEW_TAG),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                setBackgroundColor(backgroundFor(state.dark))
                val bridge = if (onContentHeight != null) {
                    RenderBridge(this) { px -> currentOnContentHeight?.invoke(px) }
                } else {
                    RenderBridge(this)
                }
                bridge.setDocument(state.markdown)
                bridge.setDark(state.dark)
                holder.bridge = bridge
                holder.markdown = state.markdown
                holder.dark = state.dark
            }
        },
        update = { webView ->
            val bridge = holder.bridge ?: return@AndroidView
            if (state.markdown != holder.markdown) {
                holder.markdown = state.markdown
                bridge.setDocument(state.markdown)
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
}

/** Test tag exposed on the WebView host node. */
const val ANSWER_WEBVIEW_TAG = "answer_webview"

private class RenderHolder {
    var bridge: RenderBridge? = null
    var markdown: String = ""
    var dark: Boolean = false
}

private fun backgroundFor(dark: Boolean): Int =
    if (dark) Color.rgb(0x11, 0x11, 0x14) else Color.WHITE
