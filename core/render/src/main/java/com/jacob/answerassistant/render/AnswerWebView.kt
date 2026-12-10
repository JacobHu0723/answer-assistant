package com.jacob.answerassistant.render

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Document state rendered by [AnswerWebView]. */
data class AnswerRenderState(
    val markdown: String,
    val dark: Boolean,
    /** Drops the page's own background so a host glass surface shows through. */
    val transparent: Boolean = false,
    /**
     * Uses the prototype's `.answer-card` typography. The history detail page sets this together
     * with [transparent]; the floating panel is transparent too but keeps the panel scale.
     */
    val detail: Boolean = false,
    /**
     * The detail page's question card: left-aligned body text at the answer card's scale, no page
     * padding, clipped by the host card. It replaces the screenshot stand-in when the recognized
     * question carries math.
     */
    val question: Boolean = false,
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
    /**
     * False for a static preview (the question card): the page never scrolls and the view must
     * not swallow the host's vertical drags, so touch is left to the parent.
     */
    interactive: Boolean = true,
    /**
     * Lets a mostly horizontal drag that starts on a wide display formula keep the gesture, so the
     * formula scrolls instead of the host page. Only the detail page, whose outer Compose
     * `verticalScroll` would otherwise take it, sets this; the floating panel scrolls its own
     * WebView and needs nothing.
     */
    panArbitration: Boolean = false,
    /** Reported true while the page holds a non-empty text selection. */
    onSelectionChanged: ((Boolean) -> Unit)? = null,
    /** Bumped when the host releases focus and the page must drop its selection. */
    clearSelectionToken: Int = 0,
) {
    val resolvedFollowLabel = followLabel ?: stringResource(R.string.render_follow)
    val holder = remember { RenderHolder() }
    // The factory runs once; read the current callback at invocation time so recomposed
    // lambdas are never stale.
    val currentOnContentHeight by rememberUpdatedState(onContentHeight)
    val currentFollowOutput by rememberUpdatedState(followOutput)
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    var following by remember { mutableStateOf(true) }
    // The page reports formula rects in CSS px (dp here); the view's touch coordinates are
    // physical px, so the bridge callback scales them by the current density.
    val density = LocalDensity.current.density
    val rectsPx = remember { mutableStateOf(emptyList<Rect>()) }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .testTag(ANSWER_WEBVIEW_TAG),
            factory = { context ->
                // A static preview (the question card) must not consume the host's drags, so its
                // touch is dropped here and the Compose scroll container keeps the gesture.
                val webView = when {
                    !interactive -> PreviewWebView(context)
                    panArbitration -> FormulaPanWebView(
                        context = context,
                        touchSlop = ViewConfiguration.get(context).scaledTouchSlop,
                        rects = { rectsPx.value },
                    )
                    else -> WebView(context)
                }
                webView.apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    isVerticalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    setBackgroundColor(backgroundFor(state.dark, state.transparent))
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
                        onSelectionChanged = if (onSelectionChanged != null) {
                            { has -> currentOnSelectionChanged?.invoke(has) }
                        } else {
                            null
                        },
                        onScrollableRects = if (panArbitration) {
                            { cssRects ->
                                rectsPx.value = cssRects.map { rect ->
                                    Rect(
                                        (rect.left * density).toInt(),
                                        (rect.top * density).toInt(),
                                        (rect.right * density).toInt(),
                                        (rect.bottom * density).toInt(),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )
                    bridge.setDocument(state.markdown, follow = followOutput)
                    bridge.setDark(state.dark)
                    bridge.setTransparent(state.transparent)
                    bridge.setVariant(state.detail)
                    bridge.setQuestion(state.question)
                    holder.bridge = bridge
                    holder.markdown = state.markdown
                    holder.dark = state.dark
                    holder.transparent = state.transparent
                    holder.detail = state.detail
                    holder.question = state.question
                    holder.clearSelectionToken = clearSelectionToken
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
                    webView.setBackgroundColor(backgroundFor(state.dark, state.transparent))
                    bridge.setDark(state.dark)
                }
                if (state.transparent != holder.transparent) {
                    holder.transparent = state.transparent
                    webView.setBackgroundColor(backgroundFor(state.dark, state.transparent))
                    bridge.setTransparent(state.transparent)
                }
                if (state.detail != holder.detail) {
                    holder.detail = state.detail
                    bridge.setVariant(state.detail)
                }
                if (state.question != holder.question) {
                    holder.question = state.question
                    bridge.setQuestion(state.question)
                }
                if (clearSelectionToken != holder.clearSelectionToken) {
                    holder.clearSelectionToken = clearSelectionToken
                    bridge.clearSelection()
                }
            },
            onRelease = { webView ->
                holder.bridge?.release()
                holder.bridge = null
                webView.stopLoading()
                webView.destroy()
            },
        )

        FollowButton(
            visible = followOutput && !following,
            contentDescription = resolvedFollowLabel,
            onClick = {
                holder.bridge?.scrollToBottom()
                // The page reports the real state after the programmatic scroll; setting it
                // here avoids a frame of the button still being visible.
                following = true
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        )
    }
}

/** Test tag exposed on the WebView host node. */
const val ANSWER_WEBVIEW_TAG = "answer_webview"

private class RenderHolder {
    var bridge: RenderBridge? = null
    var markdown: String = ""
    var dark: Boolean = false
    var transparent: Boolean = false
    var detail: Boolean = false
    var question: Boolean = false
    var clearSelectionToken: Int = 0
}

/** A render-only [WebView] that never takes touch, so the host scroll keeps the gesture. */
private class PreviewWebView(context: Context) : WebView(context) {
    override fun onTouchEvent(event: MotionEvent?): Boolean = false

    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false
}

/**
 * A [WebView] that asks the host to stay out of the gesture once a horizontal drag starts on a wide
 * formula, so the formula scrolls instead of the enclosing page.
 */
private class FormulaPanWebView(
    context: Context,
    touchSlop: Int,
    rects: () -> List<Rect>,
) : WebView(context) {

    private val gate = FormulaPanGate(
        touchSlop = touchSlop,
        rects = rects,
        requestDisallow = { disallow -> parent?.requestDisallowInterceptTouchEvent(disallow) },
    )

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        gate.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * The WebView's own backdrop. Transparent whenever the host supplies the surface (the detail glass
 * card and the floating panel); the page body is transparent there too.
 */
internal fun backgroundFor(dark: Boolean, transparent: Boolean): Int = when {
    transparent -> Color.TRANSPARENT
    dark -> DARK_BACKGROUND
    else -> Color.WHITE
}

/** `#111114`, the dark page background. Spelled as a literal so it is testable off-device. */
private const val DARK_BACKGROUND = 0xFF111114.toInt()

/** Copies a code block's text; the same label as the copy-all action. */
private fun copyTextToClipboard(context: Context, text: String) {
    // An empty block has nothing to copy; don't replace the clipboard with a blank clip (G7).
    if (text.isBlank()) return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(CODE_CLIP_LABEL, text))
}

private const val CODE_CLIP_LABEL = "answer"
