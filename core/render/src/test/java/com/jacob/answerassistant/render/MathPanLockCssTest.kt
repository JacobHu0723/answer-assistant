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

    /** The declaration block of the rule whose selector is exactly [selector]. */
    private fun ruleFor(selector: String): String {
        val page = pageHtml()
        val start = page.indexOf("\n        $selector {")
        assertTrue("the page must declare a rule for $selector", start >= 0)
        val open = page.indexOf('{', start)
        val close = page.indexOf('}', open)
        return page.substring(open + 1, close)
    }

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
