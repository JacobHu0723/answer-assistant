package com.jacob.answerassistant.render

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The real renderer page, driven in a real WebView: inline math must reach KaTeX intact even
 * when it contains `*`, which markdown-it would otherwise read as emphasis.
 */
@RunWith(AndroidJUnit4::class)
class RenderMathDeviceTest {

    @Test
    fun inline_math_survives_the_markdown_emphasis_rule() {
        val report = renderAndInspect(SAMPLE)

        assertEquals("every inline formula must reach KaTeX", 3, report.katex)
        assertEquals("no `*` inside math may open emphasis", 0, report.em)
        assertFalse("no raw dollar sign may survive", report.text.contains('$'))
    }

    @Test
    fun escaped_asterisks_are_left_alone() {
        // `\$a\\*b\$` already carries a LaTeX literal asterisk; escaping it again would produce
        // `\\*`, which markdown-it reads as a new emphasis run.
        val report = renderAndInspect("值为 ${'$'}a\\*b${'$'} 与 ${'$'}c*d${'$'}。")

        assertEquals("both formulas must render", 2, report.katex)
        assertEquals("no emphasis may appear", 0, report.em)
        assertFalse(report.text.contains('$'))
    }

    @Test
    fun code_spans_keep_their_literal_dollars() {
        val report = renderAndInspect("行内 `${'$'}a*b${'$'}` 与公式 ${'$'}c*d${'$'}。")

        assertEquals("only the formula outside code renders", 1, report.katex)
        assertTrue("the code span keeps its source", report.text.contains("\$a*b\$"))
    }

    @Test
    fun dollar_amounts_do_not_swallow_real_emphasis() {
        // Two prices read as one `$…$` span. Its body is Chinese prose, not a formula, so the
        // escaping must leave the emphasis alone and KaTeX must not be handed a price range.
        val report = renderAndInspect("价格 ${'$'}5 和 *重点* 到 ${'$'}10。")

        assertEquals("a pair of prices is not a formula", 0, report.katex)
        assertEquals("the emphasis between the prices must survive", 1, report.em)
    }

    private fun renderAndInspect(markdown: String): Report {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var raw = "null"
        // No Activity: the page only needs a WebView with a Looper, and launching an Activity
        // from an instrumentation process is refused by some OEM background-start policies.
        instrumentation.runOnMainSync {
            val webView = WebView(instrumentation.targetContext)
            webView.settings.javaScriptEnabled = true
            webView.settings.allowFileAccess = true
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript(scriptFor(markdown)) { value ->
                        raw = value
                        latch.countDown()
                    }
                }
            }
            webView.loadUrl(PAGE)
        }
        assertTrue("the page did not finish rendering", latch.await(15, TimeUnit.SECONDS))
        return Report.parse(raw)
    }

    private data class Report(val katex: Int, val em: Int, val text: String) {
        companion object {
            fun parse(raw: String): Report {
                // evaluateJavascript returns a JSON-encoded string holding our JSON payload.
                val payload = JSONTokener(raw).nextValue() as String
                val json = JSONObject(payload)
                return Report(
                    katex = json.getInt("katex"),
                    em = json.getInt("em"),
                    text = json.getString("text"),
                )
            }
        }
    }

    private companion object {
        const val PAGE = "file:///android_asset/render/index.html"

        val SAMPLE = """
            输入偏差 ${'$'}U_i^*-0${'$'} 使 ${'$'}U_c${'$'} 饱和，
            稳态时 ${'$'}U_n=U_n^*${'$'} 被给定钳制。
        """.trimIndent()

        fun scriptFor(markdown: String) = buildString {
            append("window.AnswerRender.setMarkdown(")
            append(JSONObject.quote(markdown))
            append(", false);")
            append("JSON.stringify({")
            append("katex: document.querySelectorAll('.katex').length,")
            append("em: document.querySelectorAll('em').length,")
            append("text: document.getElementById('content').textContent")
            append("})")
        }
    }
}
