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
        val report = renderAndInspect("价格 ${'$'}5·6 和 *重点* 到 ${'$'}10。")

        assertEquals("a pair of prices is not a formula", 0, report.katex)
        assertEquals("the emphasis between the prices must survive", 1, report.em)
        assertTrue("a middle dot outside math keeps its character", report.text.contains("5·6"))
    }

    @Test
    fun middle_dot_inside_text_renders_without_error() {
        // Exact stored question of session 1f84ef26-13c5-4d81-86d9-8ac685dc7f34.
        val report = renderAndInspect("${'$'}C_e=0.127\\text{V·min/r}${'$'}")

        assertEquals("the formula must render", 1, report.katex)
        assertEquals("no KaTeX error node may appear", 0, report.red)
        assertFalse("no control-word source may leak", report.text.contains("\\cdotp"))
        assertTrue("the visible glyph must be the math operator", report.visible.contains('⋅'))
    }

    @Test
    fun middle_dot_in_an_answer_body_renders_without_error() {
        // Exact answer-body formula of the same session.
        val report = renderAndInspect(
            "${'$'}\\alpha=\\dfrac{U_{nm}^*}{n_N}=\\dfrac{15}{1500}=0.01\\ \\text{V·min/r}${'$'}"
        )

        assertEquals(1, report.katex)
        assertEquals(0, report.red)
        assertFalse(report.text.contains("\\cdotp"))
        assertTrue("the visible glyph must be the math operator", report.visible.contains('⋅'))
    }

    @Test
    fun middle_dot_in_display_math_renders_without_error() {
        val report = renderAndInspect("${'$'}${'$'}C_e=0.127\\text{V·min/r}${'$'}${'$'}")

        assertEquals(1, report.katex)
        assertEquals(0, report.red)
        assertFalse(report.text.contains("\\cdotp"))
    }

    @Test
    fun middle_dot_outside_math_and_inside_code_is_untouched() {
        val report = renderAndInspect("单位是 V·min/r，行内 `${'$'}a·b${'$'}`，公式 ${'$'}c·d${'$'}。")

        assertTrue("prose keeps its middle dot", report.text.contains("V·min/r"))
        assertTrue("the code span keeps its source", report.text.contains("\$a·b\$"))
        assertEquals("only the formula outside code renders", 1, report.katex)
        assertEquals(0, report.red)
    }

    @Test
    fun escaped_dollar_amounts_are_not_normalized() {
        // `\$` is not a delimiter, so the middle dot between the escaped dollars must survive
        // while the real formula's dot is normalized.
        val report = normalizeInline("\\${'$'}a·b\\${'$'} 与 ${'$'}c·d${'$'}")

        assertEquals("\\${'$'}a·b\\${'$'} 与 ${'$'}c⋅d${'$'}", report)
    }

    @Test
    fun an_escaped_dollar_does_not_consume_the_next_formula() {
        // The escaped `$` must not pair with the next formula's opening `$`; otherwise the
        // formula after it is left unnormalized.
        val report = normalizeInline("成本 \\${'$'}5，单位 ${'$'}V·min/r${'$'}")

        assertEquals("成本 \\${'$'}5，单位 ${'$'}V⋅min/r${'$'}", report)
    }

    private fun normalizeInline(text: String): String {
        val script = "JSON.stringify({text: window.AnswerMath.normalizeInlineMath(" +
            JSONObject.quote(text) + ")})"
        val payload = JSONTokener(runScript(script)).nextValue() as String
        return JSONObject(payload).getString("text")
    }

    private fun renderAndInspect(markdown: String): Report {
        val script = buildString {
            append("window.AnswerRender.setMarkdown(")
            append(JSONObject.quote(markdown))
            append(", false);")
            append("JSON.stringify({")
            append("katex: document.querySelectorAll('.katex').length,")
            append("em: document.querySelectorAll('em').length,")
            append("red: document.querySelectorAll('mstyle[mathcolor=\"#cc0000\"]').length,")
            append("visible: Array.from(document.querySelectorAll('.katex-html'))")
            append(".map(function (n) { return n.textContent; }).join(''),")
            append("text: document.getElementById('content').textContent")
            append("})")
        }
        return Report.parse(runScript(script))
    }

    private fun runScript(script: String): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var raw = "null"
        var webView: WebView? = null
        // No Activity: the page only needs a WebView with a Looper, and launching an Activity
        // from an instrumentation process is refused by some OEM background-start policies.
        instrumentation.runOnMainSync {
            val view = WebView(instrumentation.targetContext)
            webView = view
            view.settings.javaScriptEnabled = true
            view.settings.allowFileAccess = true
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript(script) { value ->
                        raw = value
                        latch.countDown()
                    }
                }
            }
            view.loadUrl(PAGE)
        }
        val finished = latch.await(15, TimeUnit.SECONDS)
        instrumentation.runOnMainSync { webView?.destroy() }
        assertTrue("the page did not finish rendering", finished)
        return raw
    }

    private data class Report(val katex: Int, val em: Int, val red: Int, val visible: String, val text: String) {
        companion object {
            fun parse(raw: String): Report {
                // evaluateJavascript returns a JSON-encoded string holding our JSON payload.
                val payload = JSONTokener(raw).nextValue() as String
                val json = JSONObject(payload)
                return Report(
                    katex = json.getInt("katex"),
                    em = json.getInt("em"),
                    red = json.getInt("red"),
                    visible = json.getString("visible"),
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
    }
}
