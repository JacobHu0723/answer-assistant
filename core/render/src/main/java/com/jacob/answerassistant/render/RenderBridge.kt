package com.jacob.answerassistant.render

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.VisibleForTesting
import org.json.JSONArray
import org.json.JSONObject

/**
 * Kotlin side of the offline renderer in `assets/render/`.
 *
 * JavaScript calls issued before [index.html] finished loading are queued and
 * flushed from [WebViewClient.onPageFinished]. [appendChunk] batches incoming
 * streaming chunks into at most one JavaScript call per [APPEND_THROTTLE_MS].
 *
 * When [onContentHeight] is provided, the page reports the rendered height of
 * `#content` (CSS px) through the `AnswerAndroid` JavaScript interface. When
 * [onFollowState] is provided, it reports whether the page is currently following
 * the bottom, so the host can show its explicit 跟随 button. When [onCopyCode] is
 * provided, each code block's 「复制」 control hands its text to the host, which
 * copies it to the clipboard (Spec §9). When [onSelectionChanged] is provided, it
 * reports whether the page holds a non-empty text selection; the page also holds
 * back streamed chunks while a selection exists so a re-render cannot destroy it.
 * When [onScrollableRects] is provided, the page reports the viewport rect of every
 * display formula that can scroll horizontally, so the host can tell a horizontal drag
 * that starts on one from a drag that starts on ordinary text.
 */
class RenderBridge(
    private val webView: WebView,
    onContentHeight: ((Int) -> Unit)? = null,
    onFollowState: ((Boolean) -> Unit)? = null,
    onCopyCode: ((String) -> Unit)? = null,
    onSelectionChanged: ((Boolean) -> Unit)? = null,
    onScrollableRects: ((List<Rect>) -> Unit)? = null,
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingCalls = ArrayDeque<String>()
    private val appendBuffer = StringBuilder()

    @Volatile
    private var pageReady = false

    @Volatile
    private var released = false

    private var lastAppendEmitAt = 0L
    private var appendFlushScheduled = false
    private var markdown = ""

    private val flushAppendRunnable = Runnable { flushAppendBuffer() }

    init {
        require(Looper.myLooper() == Looper.getMainLooper()) {
            "RenderBridge must be created on the main thread"
        }
        configureSettings()
        webView.webViewClient = RenderWebViewClient()
        if (onContentHeight != null || onFollowState != null || onCopyCode != null ||
            onSelectionChanged != null || onScrollableRects != null
        ) {
            webView.addJavascriptInterface(
                PageBridge(
                    onContentHeight,
                    onFollowState,
                    onCopyCode,
                    onSelectionChanged,
                    onScrollableRects,
                ),
                INTERFACE_NAME,
            )
        }
        webView.loadUrl(PAGE_URL)
    }

    /**
     * Replaces the whole document. Re-renders Markdown and math from scratch. When [follow] is
     * true and the page is stuck to the bottom, it scrolls to the new end after rendering.
     */
    fun setDocument(markdown: String, follow: Boolean = false) = runOnMain {
        this@RenderBridge.markdown = markdown
        appendBuffer.setLength(0)
        lastAppendEmitAt = SystemClock.uptimeMillis()
        emit("window.AnswerRender.setMarkdown(${JSONObject.quote(markdown)}, $follow)")
    }

    /** Appends a streaming chunk; calls are throttled to one per [APPEND_THROTTLE_MS]. */
    fun appendChunk(chunk: String) = runOnMain {
        if (chunk.isEmpty()) return@runOnMain
        markdown += chunk
        appendBuffer.append(chunk)
        val waitMs = APPEND_THROTTLE_MS - (SystemClock.uptimeMillis() - lastAppendEmitAt)
        if (waitMs <= 0L) {
            flushAppendBuffer()
        } else if (!appendFlushScheduled) {
            appendFlushScheduled = true
            mainHandler.postDelayed(flushAppendRunnable, waitMs)
        }
    }

    /** Switches the CSS variable palette in the page. */
    fun setDark(dark: Boolean) = runOnMain {
        emit("window.AnswerRender.setTheme($dark)")
    }

    /**
     * Switches the page typography between the floating panel's base scale and the detail page's
     * `.answer-card` scale. Independent of [setTransparent]: the panel sits on glass too, but keeps
     * the panel scale.
     */
    fun setVariant(detail: Boolean) = runOnMain {
        emit(variantScript(detail))
    }

    /** Drops the page's own background so the host's glass surface shows through. */
    fun setTransparent(transparent: Boolean) = runOnMain {
        emit(transparentScript(transparent))
    }

    /** Switches the page to the clipped, left-aligned question-card layout. */
    fun setQuestion(question: Boolean) = runOnMain {
        emit(questionScript(question))
    }

    /** Scrolls the page to the end of the rendered document. */
    fun scrollToBottom() = runOnMain {
        emit("window.AnswerRender.scrollToBottom()")
    }

    /** Copies the latest Markdown source (not rendered HTML) to the clipboard. */
    fun copyAll() = runOnMain {
        val clipboard = webView.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, markdown))
    }

    /** Asks the page to drop its text selection and flush chunks held back while selecting. */
    fun clearSelection() = runOnMain {
        emit("window.AnswerRender.clearSelection()")
    }

    /** Drops queued work; the caller destroys the [WebView] afterwards. */
    internal fun release() {
        released = true
        mainHandler.removeCallbacks(flushAppendRunnable)
        appendFlushScheduled = false
        pendingCalls.clear()
        appendBuffer.setLength(0)
        pageReady = false
        webView.removeJavascriptInterface(INTERFACE_NAME)
        webView.webViewClient = WebViewClient()
    }

    @VisibleForTesting
    internal fun isPageReady(): Boolean = pageReady

    private fun configureSettings() = with(webView.settings) {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        blockNetworkLoads = true
        @Suppress("DEPRECATION")
        allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        allowUniversalAccessFromFileURLs = false
        textZoom = 100
        setSupportZoom(false)
        builtInZoomControls = false
        mediaPlaybackRequiresUserGesture = true
    }

    private fun flushAppendBuffer() {
        appendFlushScheduled = false
        if (appendBuffer.isEmpty()) return
        val chunk = appendBuffer.toString()
        appendBuffer.setLength(0)
        lastAppendEmitAt = SystemClock.uptimeMillis()
        emit("window.AnswerRender.appendChunk(${JSONObject.quote(chunk)})")
    }

    private fun emit(script: String) {
        if (!pageReady) {
            pendingCalls.addLast(script)
            return
        }
        webView.evaluateJavascript(script, null)
    }

    private fun flushPendingCalls() {
        while (pendingCalls.isNotEmpty()) {
            webView.evaluateJavascript(pendingCalls.removeFirst(), null)
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    /**
     * Receives page callbacks. Called on the JavaScript bridge thread, so every value is handed
     * to the main thread and dropped after [release]. `internal` rather than private: WebView
     * invokes the annotated methods reflectively, which requires a public JVM class.
     */
    internal inner class PageBridge(
        private val onContentHeight: ((Int) -> Unit)?,
        private val onFollowState: ((Boolean) -> Unit)?,
        private val onCopyCode: ((String) -> Unit)?,
        private val onSelectionChanged: ((Boolean) -> Unit)?,
        private val onScrollableRects: ((List<Rect>) -> Unit)?,
    ) {

        @JavascriptInterface
        fun onContentHeight(px: Int) {
            val callback = onContentHeight ?: return
            val clamped = clampContentHeight(px)
            mainHandler.post {
                if (!released) {
                    callback(clamped)
                }
            }
        }

        @JavascriptInterface
        fun onFollowState(following: Boolean) {
            val callback = onFollowState ?: return
            mainHandler.post {
                if (!released) {
                    callback(following)
                }
            }
        }

        @JavascriptInterface
        fun onCopyCode(text: String) {
            val callback = onCopyCode ?: return
            mainHandler.post {
                if (!released) {
                    callback(text)
                }
            }
        }

        @JavascriptInterface
        fun onSelectionChanged(hasSelection: Boolean) {
            val callback = onSelectionChanged ?: return
            mainHandler.post {
                if (!released) {
                    callback(hasSelection)
                }
            }
        }

        @JavascriptInterface
        fun onScrollableRects(json: String) {
            val callback = onScrollableRects ?: return
            val rects = parseScrollableRects(json)
            mainHandler.post {
                if (!released) {
                    callback(rects)
                }
            }
        }
    }

    private inner class RenderWebViewClient : WebViewClient() {

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            return !isAllowedRenderNavigation(request.url.toString())
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (!isAllowedRenderNavigation(url)) return
            pageReady = true
            flushPendingCalls()
            flushAppendBuffer()
        }
    }

    private companion object {
        const val PAGE_URL = "file:///android_asset/render/index.html"
        const val APPEND_THROTTLE_MS = 100L
        const val CLIP_LABEL = "answer"
        const val INTERFACE_NAME = "AnswerAndroid"
    }
}

private const val RENDER_ASSET_PATH = "/android_asset/render/index.html"

/**
 * Defense-in-depth navigation guard: only the bundled renderer page may be loaded, including its
 * fragment form. The previous prefix check accepted `render/../...` paths (M1). `allowFileAccess`
 * and `blockNetworkLoads` already close the main paths, but model output must never widen them.
 */
internal fun isAllowedRenderNavigation(url: String): Boolean {
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
    return uri.scheme == "file" &&
        uri.authority.isNullOrEmpty() &&
        uri.path == RENDER_ASSET_PATH
}

/** The one script that flips the page's detail/panel typography. */
internal fun variantScript(detail: Boolean): String =
    "window.AnswerRender.setVariant($detail)"

/** The one script that flips the page's own background on or off. */
internal fun transparentScript(transparent: Boolean): String =
    "window.AnswerRender.setTransparent($transparent)"

/** The one script that flips the question-card layout on or off. */
internal fun questionScript(question: Boolean): String =
    "window.AnswerRender.setQuestion($question)"

/**
 * Parses the page's `[[left, top, right, bottom], …]` payload. Anything unreadable becomes an
 * empty list: a malformed report must never crash the gesture gate or the renderer.
 */
internal fun parseScrollableRects(json: String?): List<Rect> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(json)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONArray(index) ?: continue
                if (item.length() < 4) continue
                add(Rect(item.getInt(0), item.getInt(1), item.getInt(2), item.getInt(3)))
            }
        }
    }.getOrDefault(emptyList())
}
