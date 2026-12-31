package com.jacob.answerassistant.render

import android.os.SystemClock
import android.view.View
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
    fun streamed_detail_stays_at_top_and_does_not_leak_the_trailing_margin() = withPage { view ->
        val report = evalJs(view, """
            (function() {
                var api = window.AnswerRender;
                api.setVariant(true);
                api.setTransparent(true);
                api.setMarkdown('答案：A', false);
                api.appendChunk('\n\n依据。'.repeat(80));
                var content = document.getElementById('content');
                return JSON.stringify({
                    top: content.firstElementChild.getBoundingClientRect().top,
                    extra: document.documentElement.scrollHeight - Math.ceil(content.getBoundingClientRect().height)
                });
            })()
        """.trimIndent())
        val result = JSONObject(report)
        assertTrue(report, result.getDouble("top") >= 0)
        assertTrue(report, result.getDouble("extra") <= 1)
    }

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

        assertEquals("the formula must render", 1, report.katex)
        assertEquals("no KaTeX error node may appear", 0, report.red)
        assertFalse("no control-word source may leak", report.text.contains("\\cdotp"))
        assertTrue("the visible glyph must be the math operator", report.visible.contains('⋅'))
    }

    @Test
    fun middle_dot_in_display_math_renders_without_error() {
        val report = renderAndInspect("${'$'}${'$'}C_e=0.127\\text{V·min/r}${'$'}${'$'}")

        assertEquals("the display formula must render", 1, report.katex)
        assertEquals("no KaTeX error node may appear", 0, report.red)
        assertFalse("no control-word source may leak", report.text.contains("\\cdotp"))
    }

    @Test
    fun middle_dot_outside_math_and_inside_code_is_untouched() {
        val report = renderAndInspect("单位是 V·min/r，行内 `${'$'}a·b${'$'}`，公式 ${'$'}c·d${'$'}。")

        assertTrue("prose keeps its middle dot", report.text.contains("V·min/r"))
        assertTrue("the code span keeps its source", report.text.contains("\$a·b\$"))
        assertEquals("only the formula outside code renders", 1, report.katex)
        assertEquals("no KaTeX error node may appear", 0, report.red)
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

    @Test
    fun a_doubled_backslash_does_not_let_the_asterisk_swallow_the_dollar() {
        // `\\` is a literal backslash to Markdown, so the `*` after it is a live delimiter; only
        // an odd run of backslashes escapes the mark. Left alone, it opens emphasis that eats the
        // formula's closing `$` and the formula never reaches KaTeX.
        val report = renderAndInspect("值为 ${'$'}a\\\\*b${'$'} 到 c*。")

        assertEquals("the formula must still reach KaTeX", 1, report.katex)
        assertEquals("the asterisk after a doubled backslash must not open emphasis", 0, report.em)
        assertTrue("the trailing asterisk must stay literal text", report.text.contains("到 c*"))
    }

    @Test
    fun an_odd_backslash_run_still_protects_the_asterisk() {
        // Three backslashes are one literal `\\` plus an escaped `*`, so the mark stays untouched.
        val report = renderAndInspect("值为 ${'$'}a\\\\\\*b${'$'} 到 c*。")

        assertEquals("the formula must still reach KaTeX", 1, report.katex)
        assertEquals("an escaped asterisk must not open emphasis", 0, report.em)
    }

    @Test
    fun an_inline_matrix_keeps_its_rows() {
        // Exact list item of a Cramer-rule answer: `\\` breaks the rows of an inline vmatrix.
        // Markdown collapses `\\` to `\` when the formula is not shielded from it, and KaTeX then
        // paints the leftover backslash in red with every cell on one line.
        withPage { webView ->
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote(INLINE_MATRIX)}, false); 'ok'",
            )

            val report = evalJs(webView, INLINE_MATRIX_SCRIPT)
            assertTrue("no KaTeX error node may appear, saw $report",
                report.contains("\"red\":0"))
            assertTrue("the vmatrix must keep its two rows, saw $report",
                report.contains("\"rows\":2"))
        }
    }

    @Test
    fun display_math_keeps_its_asterisk() {
        // Display math is stashed before the Markdown pass, so its `*` never opens emphasis.
        val report = renderAndInspect("${'$'}${'$'}a*b${'$'}${'$'}")

        assertEquals("the display formula must render", 1, report.katex)
        assertEquals("no emphasis may appear", 0, report.em)
        assertFalse("no raw delimiter may survive", report.text.contains("$$"))
    }

    @Test
    fun an_unclosed_inline_dollar_keeps_the_emphasis() {
        // A lone `$` is not a delimiter: the text stays literal and the emphasis still works.
        val report = renderAndInspect("成本 ${'$'}5 和 *重点*")

        assertEquals("an unclosed dollar is not a formula", 0, report.katex)
        assertEquals("the emphasis must survive", 1, report.em)
        assertTrue("the price must stay literal", report.text.contains("\$5"))
    }

    @Test
    fun a_wide_display_formula_shows_that_it_can_scroll() {
        withPage { webView ->
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'",
            )

            val before = awaitJsContains(webView, MATH_SCROLL_STATE_SCRIPT, "\"scrollable\":true")
            assertTrue("a formula wider than the card must be marked scrollable, saw $before",
                before.contains("\"scrollable\":true"))
            assertFalse("the fade must show until the reader reaches the end, saw $before",
                before.contains("\"atEnd\":true"))
            assertFalse("the right edge must fade while scrollable, saw $before",
                before.contains("\"mask\":\"none\""))
            assertTrue("a scrollable formula must lock the vertical axis, saw $before",
                before.contains("\"touchAction\":\"pan-x\""))

            evalJs(webView, SCROLL_MATH_TO_END_SCRIPT)
            val atEnd = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
            assertTrue("the fade must disappear at the end, saw $atEnd",
                atEnd.contains("\"atEnd\":true"))
            assertTrue("the mask must be removed at the end, saw $atEnd",
                atEnd.contains("\"mask\":\"none\""))

            evalJs(webView, SCROLL_MATH_TO_START_SCRIPT)
            val back = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
            assertFalse("scrolling back must bring the fade back, saw $back",
                back.contains("\"atEnd\":true"))
            assertFalse("scrolling back must restore the mask, saw $back",
                back.contains("\"mask\":\"none\""))
        }
    }

    @Test
    fun a_formula_that_fits_has_no_fade() {
        withPage { webView ->
            val before = scrollStateVersion(webView)
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote("\$\$x^2 + y^2 = z^2\$\$")}, false); 'ok'",
            )

            // Waiting for a measurement rather than for `scrollable:false` is the whole point:
            // false is also the pre-measurement default, so the older form passed before the
            // page had looked at the formula at all.
            val state = awaitScrollUpdate(webView, before)
            assertFalse("a formula that fits must not be marked scrollable, saw $state",
                state.contains("\"scrollable\":true"))
            assertTrue("a formula that fits must keep its right edge, saw $state",
                state.contains("\"mask\":\"none\""))
            assertTrue("a formula that fits must keep the default touch action, saw $state",
                state.contains("\"touchAction\":\"auto\""))
        }
    }

    @Test
    fun the_question_card_never_offers_a_horizontal_scroll() {
        // The question card's WebView drops touch, so a scroll hint there would promise a
        // gesture the reader cannot perform.
        withPage { webView ->
            // First prove this formula *is* scrollable, so the assertion below cannot pass just
            // because nothing was measured yet.
            val before = scrollStateVersion(webView)
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'",
            )
            val wide = awaitScrollUpdate(webView, before)
            assertTrue("the wide formula must be scrollable first, saw $wide",
                wide.contains("\"scrollable\":true"))

            val beforeQuestion = scrollStateVersion(webView)
            evalJs(webView, "window.AnswerRender.setQuestion(true); 'ok'")

            // The switch recomputes on its own; wait for that measurement, not the default.
            val state = awaitScrollUpdate(webView, beforeQuestion)
            assertFalse("the question card must not be marked scrollable, saw $state",
                state.contains("\"scrollable\":true"))
            assertTrue("the question card must show no fade, saw $state",
                state.contains("\"mask\":\"none\""))
        }
    }

    @Test
    fun a_streamed_render_keeps_the_scroll_mark() {
        // Every chunk re-renders and rebuilds the formula nodes; the mark must be recomputed.
        withPage { webView ->
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'",
            )
            awaitJsContains(webView, MATH_SCROLL_STATE_SCRIPT, "\"scrollable\":true")

            evalJs(webView, "window.AnswerRender.appendChunk('\\n\\n补充说明。'); 'ok'")
            val state = awaitJsContains(webView, MATH_SCROLL_STATE_SCRIPT, "\"scrollable\":true")
            assertTrue("a re-rendered formula must be re-marked, saw $state",
                state.contains("\"scrollable\":true"))
        }
    }

    @Test
    fun a_wide_formula_reports_its_scroll_rect() {
        withPage { webView ->
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'",
            )
            val report = evalJs(
                webView,
                "JSON.stringify((function(){var r=window.AnswerRender.scrollableRects();" +
                    "return {count:r.length,first:r[0]||null};})())",
            )
            assertTrue("exactly one scrollable rect, saw $report", report.contains("\"count\":1"))
            assertTrue("the rect must be reported, saw $report", report.contains("\"first\":["))
        }
    }

    @Test
    fun a_fitting_formula_and_the_question_card_report_no_scroll_rect() {
        withPage { webView ->
            evalJs(webView, "window.AnswerRender.setMarkdown(\"\\\$\\\$x=1\\\$\\\$\", false); 'ok'")
            val fitting = evalJs(
                webView,
                "JSON.stringify({count:window.AnswerRender.scrollableRects().length})",
            )
            assertTrue("a fitting formula must report none, saw $fitting",
                fitting.contains("\"count\":0"))

            evalJs(webView, "window.AnswerRender.setQuestion(true); 'ok'")
            evalJs(
                webView,
                "window.AnswerRender.setMarkdown(${JSONObject.quote(WIDE_FORMULA)}, false); 'ok'",
            )
            val question = evalJs(
                webView,
                "JSON.stringify({count:window.AnswerRender.scrollableRects().length})",
            )
            assertTrue("the question card must report none, saw $question",
                question.contains("\"count\":0"))
        }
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
            // KaTeX paints a parse error as `.katex-error`, and an undefined command in text
            // mode as `mstyle[mathcolor]`, so the selector no longer depends on KaTeX's default
            // colour value. It also matches a deliberate `\color{…}`; the cases below contain no
            // colour command, so a hit here means a fragment was coloured as an error.
            append("red: document.querySelectorAll('.katex-error, mstyle[mathcolor]').length,")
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

    /**
     * Loads the page once and hands the live WebView to [block], then tears it down.
     *
     * The view is measured and laid out to [PAGE_WIDTH_PX] because a WebView that was never
     * attached to a window has no viewport at all: `window.innerWidth` is 0 and every
     * `clientWidth` collapses, so `scrollWidth > clientWidth` is true for any formula and the
     * scroll mark cannot be measured. Laying it out by hand gives the page the width a real
     * answer card has, without needing an Activity (which this device refuses to launch from
     * an instrumentation process).
     */
    private fun withPage(block: (WebView) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var webView: WebView? = null
        instrumentation.runOnMainSync {
            val view = WebView(instrumentation.targetContext)
            webView = view
            view.settings.javaScriptEnabled = true
            view.settings.allowFileAccess = true
            view.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    layoutForMeasurement(view)
                    latch.countDown()
                }
            }
            view.loadUrl(PAGE)
        }
        val loaded = latch.await(15, TimeUnit.SECONDS)
        try {
            assertTrue("the page did not finish loading", loaded)
            block(webView!!)
        } finally {
            instrumentation.runOnMainSync { webView?.destroy() }
        }
    }

    /** Gives an unwindowed WebView a viewport so CSS widths mean something. */
    private fun layoutForMeasurement(view: WebView) {
        val width = View.MeasureSpec.makeMeasureSpec(PAGE_WIDTH_PX, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(PAGE_HEIGHT_PX, View.MeasureSpec.EXACTLY)
        view.measure(width, height)
        view.layout(0, 0, PAGE_WIDTH_PX, PAGE_HEIGHT_PX)
    }

    /** Evaluates [script] and decodes the JSON-encoded string it returns. */
    private fun evalJs(webView: WebView, script: String): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var raw = "null"
        instrumentation.runOnMainSync {
            webView.evaluateJavascript(script) { value ->
                raw = value
                latch.countDown()
            }
        }
        assertTrue("evaluateJavascript timed out for: $script", latch.await(5, TimeUnit.SECONDS))
        return JSONTokener(raw).nextValue() as? String ?: raw
    }

    /** How many times the page's scroll marks have needed recomputing so far. */
    private fun scrollStateVersion(webView: WebView): Int =
        evalJs(webView, SCROLL_STATE_VERSION_SCRIPT).trim().toIntOrNull() ?: 0

    /**
     * Waits until the page has measured the scroll marks of the current DOM, then returns them.
     * Waiting on the version rather than on "a measurement happened" is what separates "measured,
     * and the answer is no" from "not measured yet": the class list alone cannot tell them apart,
     * and a measurement of the *previous* DOM landing after the test's mutation would otherwise
     * end the wait with stale marks.
     */
    private fun awaitScrollUpdate(
        webView: WebView,
        since: Int,
        timeoutMs: Long = 5_000,
    ): String {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last = ""
        while (SystemClock.uptimeMillis() < deadline) {
            if (scrollStateVersion(webView) > since &&
                evalJs(webView, SCROLL_STATE_CURRENT_SCRIPT) == "true") {
                return evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
            }
            last = evalJs(webView, MATH_SCROLL_STATE_SCRIPT)
            Thread.sleep(50)
        }
        throw AssertionError("the page never measured its formulas; last state $last")
    }

    /** Polls [script] until its decoded result contains [needle], or the timeout expires. */
    private fun awaitJsContains(
        webView: WebView,
        script: String,
        needle: String,
        timeoutMs: Long = 5_000,
    ): String {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last = ""
        while (SystemClock.uptimeMillis() < deadline) {
            last = evalJs(webView, script)
            if (last.contains(needle)) return last
            Thread.sleep(50)
        }
        return last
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

        /**
         * The width the page is laid out to for measurement, in CSS px. This is not the device's
         * 1440px: an unattached WebView's viewport is exactly what `measure`/`layout` give it, and
         * the assertions only need *a* width at which [WIDE_FORMULA] overflows and a short formula
         * does not. 1080 does both with room to spare, so it stays readable as "the card's content
         * width" even though the real card is 1440 − 2×32 = 1376 physical px.
         */
        const val PAGE_WIDTH_PX = 1080
        const val PAGE_HEIGHT_PX = 2400

        const val WIDE_FORMULA =
            "\$\$U_{d0} = C_e n + I_{dL} R = 0.127 \\times 500 + 10 \\times 2 " +
                "= 63.5 + 20 = 83.5\\text{V}\$\$"
        const val SCROLL_STATE_VERSION_SCRIPT =
            "String(window.AnswerRender.stats.scrollStateVersion)"
        const val SCROLL_STATE_CURRENT_SCRIPT =
            "String(window.AnswerRender.stats.measuredVersion == " +
                "window.AnswerRender.stats.scrollStateVersion)"
        const val MATH_SCROLL_STATE_SCRIPT =
            "(function(){var b=document.querySelector('.katex-display');" +
                "if(!b){return '{\"missing\":true}';}" +
                "var s=getComputedStyle(b);" +
                "return JSON.stringify({scrollable:b.classList.contains('is-scrollable')," +
                "atEnd:b.classList.contains('is-scrolled-end')," +
                "clientWidth:b.clientWidth,scrollWidth:b.scrollWidth," +
                "viewport:window.innerWidth," +
                "touchAction:s.touchAction," +
                "mask:s.maskImage||s.webkitMaskImage||'none'});})()"
        /** The stored list item that exposed the row-break loss, minus the surrounding list. */
        const val INLINE_MATRIX =
            "\$\\begin{vmatrix}-1&2\\\\1&1\\end{vmatrix}=(-1)(1)-(2)(1)=-1-2=-3\$"

        /**
         * `rows` counts the row spans of the matrix's first column: two for a 2×2, one when the
         * row break is gone and all four cells land on a single line.
         */
        const val INLINE_MATRIX_SCRIPT =
            "JSON.stringify({" +
                "katex:document.querySelectorAll('.katex').length," +
                "red:document.querySelectorAll('.katex-error,mstyle[mathcolor]').length," +
                "rows:(function(){var c=document.querySelector('.katex .mtable .vlist');" +
                "return c?c.querySelectorAll(':scope > span').length:-1;})()})"

        const val SCROLL_MATH_TO_END_SCRIPT =
            "(function(){var b=document.querySelector('.katex-display');" +
                "b.scrollLeft=b.scrollWidth;b.dispatchEvent(new Event('scroll'));return 'ok';})()"
        const val SCROLL_MATH_TO_START_SCRIPT =
            "(function(){var b=document.querySelector('.katex-display');" +
                "b.scrollLeft=0;b.dispatchEvent(new Event('scroll'));return 'ok';})()"

        val SAMPLE = """
            输入偏差 ${'$'}U_i^*-0${'$'} 使 ${'$'}U_c${'$'} 饱和，
            稳态时 ${'$'}U_n=U_n^*${'$'} 被给定钳制。
        """.trimIndent()
    }
}
