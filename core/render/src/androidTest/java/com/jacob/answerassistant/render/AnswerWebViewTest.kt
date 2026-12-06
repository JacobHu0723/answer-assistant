package com.jacob.answerassistant.render

import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.json.JSONTokener
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnswerWebViewTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test
    fun web_view_is_present_and_loads_renderer() {
        compose.setContent {
            AnswerWebView(AnswerRenderState("## 第 1 题\n答案：\$x=1\$", dark = false))
        }
        compose.onNodeWithTag("answer_webview").assertExists()
    }

    @Test
    fun renders_chinese_markdown_and_inline_math() {
        val (webView, bridge) = createBridge()
        bridge.setDocument("## 第 1 题\n\n答案：\$x=1\$\n\n\$\$\nx^2 + y^2 = z^2\n\$\$")
        awaitReady(bridge)

        val html = awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "第 1 题")
        assertTrue("rendered text was: $html", html.contains("第 1 题"))
        val katexCount = evalJs(webView, KATEX_COUNT_SCRIPT).toIntOrNull() ?: 0
        assertTrue("expected inline and display KaTeX output, saw $katexCount", katexCount >= 2)
    }

    @Test
    fun unclosed_display_math_stays_plain_text() {
        val (webView, bridge) = createBridge()
        bridge.setDocument("未闭合的公式 \$\$x^2 还没有结束")
        awaitReady(bridge)

        val text = awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "x^2")
        assertTrue("unclosed math should stay visible as text, was: $text", text.contains("\$\$x^2"))
        assertEquals(0, evalJs(webView, KATEX_COUNT_SCRIPT).toIntOrNull() ?: -1)
    }

    @Test
    fun math_inside_code_span_is_not_rendered() {
        val (webView, bridge) = createBridge()
        bridge.setDocument("代码 `\$\$x\$\$` 保持原样")
        awaitReady(bridge)

        val text = awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "x")
        assertTrue("code span should keep literal delimiters, was: $text", text.contains("\$\$x\$\$"))
        assertEquals(0, evalJs(webView, KATEX_COUNT_SCRIPT).toIntOrNull() ?: -1)
    }

    @Test
    fun copy_all_copies_markdown_not_html() {
        val (_, bridge) = createBridge()
        val markdown = "## 第 2 题\n答案：\$y=2\$"
        bridge.setDocument(markdown)
        awaitReady(bridge)

        instrumentation.runOnMainSync { bridge.copyAll() }

        val clipboard = instrumentation.targetContext
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        var copied: String? = null
        instrumentation.runOnMainSync {
            copied = clipboard.primaryClip?.getItemAt(0)?.coerceToText(instrumentation.targetContext)?.toString()
        }
        assertEquals(markdown, copied)
    }

    @Test
    fun append_chunk_is_throttled_and_eventually_complete() {
        val (webView, bridge) = createBridge()
        bridge.setDocument("")
        awaitReady(bridge)

        instrumentation.runOnMainSync {
            repeat(8) { index -> bridge.appendChunk("<$index>") }
        }

        val immediateCalls = evalJs(webView, APPEND_CALLS_SCRIPT).toIntOrNull() ?: 0
        assertTrue("appendChunk should batch calls, saw $immediateCalls", immediateCalls <= 2)

        val text = awaitJsContains(webView, APPENDED_TEXT_SCRIPT, "<7>", timeoutMs = 5_000)
        assertTrue("final text was: $text", (0..7).all { text.contains("<$it>") })
        val finalCalls = evalJs(webView, APPEND_CALLS_SCRIPT).toIntOrNull() ?: 0
        assertTrue("appendChunk should throttle, saw $finalCalls calls", finalCalls <= 4)
    }

    @Test
    fun reports_content_height_when_a_callback_is_registered() {
        val reported = AtomicInteger()
        val latch = CountDownLatch(1)
        var bridge: RenderBridge? = null
        instrumentation.runOnMainSync {
            val view = WebView(compose.activity)
            compose.activity.setContentView(view)
            bridge = RenderBridge(
                webView = view,
                onContentHeight = { px ->
                    reported.set(px)
                    if (px > 0) latch.countDown()
                },
            )
        }
        bridge!!.setDocument("## 第 1 题\n\n答案：\$x=1\$\n\n正文内容")

        assertTrue(
            "expected a positive content height report",
            latch.await(10, TimeUnit.SECONDS),
        )
        assertTrue("reported height should be positive, was ${reported.get()}", reported.get() > 0)
    }

    @Test
    fun selection_changes_are_reported_to_the_host() {
        val reported = LinkedBlockingQueue<Boolean>()
        val (webView, bridge) = createBridge(onSelectionChanged = { reported.add(it) })
        bridge.setDocument("## 第 1 题\n\n答案：选中这段文字。")
        awaitReady(bridge)

        evalJs(webView, SELECT_ALL_SCRIPT)
        assertEquals("a new selection must report true", true, reported.poll(5, TimeUnit.SECONDS))

        evalJs(webView, CLEAR_SELECTION_SCRIPT)
        assertEquals("a cleared selection must report false", false, reported.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun appends_are_held_while_text_is_selected_then_flushed_on_clear() {
        val (webView, bridge) = createBridge()
        bridge.setDocument("## 第 1 题\n\n答案：先选中这段文字。", follow = true)
        awaitReady(bridge)
        awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "先选中")

        evalJs(webView, SELECT_ALL_SCRIPT)
        val before = evalJs(webView, CONTENT_TEXT_SCRIPT)

        instrumentation.runOnMainSync { bridge.appendChunk("\n\n追加的段落") }
        SystemClock.sleep(400)

        assertEquals(
            "a selected answer must not be re-rendered under the user's hands",
            before,
            evalJs(webView, CONTENT_TEXT_SCRIPT),
        )
        assertTrue(evalJs(webView, "String(window.getSelection())").isNotBlank())

        evalJs(webView, CLEAR_SELECTION_SCRIPT)
        val flushed = awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "追加的段落")
        assertTrue("the held chunk must render after clearing, was: $flushed", flushed.contains("追加的段落"))
    }

    @Test
    fun clear_selection_drops_the_selection_and_flushes_held_chunks() {
        val (webView, bridge) = createBridge()
        bridge.setDocument("## 第 1 题\n\n答案：先选中这段文字。", follow = true)
        awaitReady(bridge)
        awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "先选中")

        evalJs(webView, SELECT_ALL_SCRIPT)
        instrumentation.runOnMainSync { bridge.appendChunk("\n\n追加的段落") }
        SystemClock.sleep(400)
        assertTrue(evalJs(webView, "String(window.getSelection())").isNotBlank())

        instrumentation.runOnMainSync { bridge.clearSelection() }

        assertTrue(evalJs(webView, "String(window.getSelection())").isBlank())
        val flushed = awaitJsContains(webView, CONTENT_TEXT_SCRIPT, "追加的段落")
        assertTrue("clearSelection must flush held chunks, was: $flushed", flushed.contains("追加的段落"))
    }

    private fun createBridge(
        onSelectionChanged: ((Boolean) -> Unit)? = null,
    ): Pair<WebView, RenderBridge> {
        var webView: WebView? = null
        var bridge: RenderBridge? = null
        instrumentation.runOnMainSync {
            val view = WebView(compose.activity)
            compose.activity.setContentView(view)
            webView = view
            bridge = RenderBridge(view, onSelectionChanged = onSelectionChanged)
        }
        return webView!! to bridge!!
    }

    private fun awaitReady(bridge: RenderBridge) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (bridge.isPageReady()) return
            Thread.sleep(50)
        }
        fail("renderer page did not finish loading")
    }

    private fun evalJs(webView: WebView, script: String): String {
        val latch = CountDownLatch(1)
        var result: String? = null
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(script) { value ->
                result = value
                latch.countDown()
            }
        }
        if (!latch.await(5, TimeUnit.SECONDS)) {
            fail("evaluateJavascript timed out for: $script")
        }
        return decodeJsResult(result)
    }

    private fun awaitJsContains(
        webView: WebView,
        script: String,
        expected: String,
        timeoutMs: Long = 5_000,
    ): String {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last = ""
        while (SystemClock.uptimeMillis() < deadline) {
            last = evalJs(webView, script)
            if (last.contains(expected)) return last
            Thread.sleep(50)
        }
        return last
    }

    private fun decodeJsResult(value: String?): String {
        if (value == null || value == "null") return ""
        return runCatching {
            when (val decoded = JSONTokener(value).nextValue()) {
                is String -> decoded
                else -> decoded.toString()
            }
        }.getOrDefault(value)
    }

    private companion object {
        const val CONTENT_TEXT_SCRIPT = "document.getElementById('content').innerText"
        const val KATEX_COUNT_SCRIPT = "document.querySelectorAll('.katex').length"
        const val APPEND_CALLS_SCRIPT = "window.AnswerRender.stats.appendCalls"
        const val APPENDED_TEXT_SCRIPT = "document.getElementById('content').innerText"
        const val SELECT_ALL_SCRIPT =
            "(function(){var r=document.createRange();r.selectNodeContents(document.querySelector('#content p'));" +
                "var s=window.getSelection();s.removeAllRanges();s.addRange(r);return 'ok';})()"
        const val CLEAR_SELECTION_SCRIPT = "window.getSelection().removeAllRanges(); 'ok'"
    }
}
