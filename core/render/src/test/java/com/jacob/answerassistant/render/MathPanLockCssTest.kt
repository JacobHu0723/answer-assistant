package com.jacob.answerassistant.render

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A gesture that starts on a wide formula must never pan the page vertically, so the formula's
 * horizontal drag keeps tracking the finger. The rule lives in the shipped page, not in Kotlin,
 * so this reads the page itself.
 */
class MathPanLockCssTest {

    @Test
    fun a_scrollable_formula_locks_the_vertical_axis() {
        val rule = ruleFor(".katex-display.is-scrollable")

        assertThat(rule).contains("touch-action: pan-x;")
    }

    @Test
    fun a_formula_that_fits_keeps_the_default_touch_action() {
        // The base rule must stay free of `touch-action`; a formula that does not scroll has no
        // horizontal drag to protect, and its vertical swipes must keep scrolling the page.
        assertThat(ruleFor(".katex-display")).doesNotContain("touch-action")
    }

    @Test
    fun nothing_else_on_the_page_touches_the_touch_action() {
        // A second declaration — say on the detail variant, which would win on specificity —
        // silently re-enables vertical panning inside the formula, and the per-rule checks above
        // would not notice. The page must declare the property exactly once.
        val declarations = Regex("touch-action").findAll(css()).count()

        assertThat(declarations).isEqualTo(1)
    }

    /** The declaration block of the rule whose selector is exactly [selector]. */
    private fun ruleFor(selector: String): String {
        val css = css()
        val escaped = Regex.escape(selector)
        val match = Regex("(?m)^\\s*$escaped\\s*\\{").find(css)
        assertTrue("the page must declare a rule for $selector", match != null)
        val open = match!!.range.last
        val close = css.indexOf('}', open)
        assertTrue("the rule for $selector must be closed", close > open)
        return css.substring(open + 1, close)
    }

    /**
     * The page's CSS with comments removed. A commented-out declaration still matches a plain
     * substring search, so leaving comments in would let the lock be off while the test is green —
     * which is exactly the state the plan asks an executor to create when it proves the test fails.
     */
    private fun css(): String =
        Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL).replace(pageHtml(), "")

    private fun pageHtml(): String {
        // Depending on the runner, the working directory is the module or the repo root.
        val page = listOf(
            File("src/main/assets/render/index.html"),
            File("core/render/src/main/assets/render/index.html"),
        ).firstOrNull { it.isFile }
        assertTrue(
            "the render page must be readable from the test's working directory",
            page != null,
        )
        return page!!.readText()
    }
}
