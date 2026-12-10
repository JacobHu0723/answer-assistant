package com.jacob.answerassistant.render

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Parsing of the page's `onScrollableRects` payload. Robolectric supplies a real [Rect]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScrollableRectsParseTest {

    @Test
    fun parses_each_quadruple_into_a_rect() {
        assertEquals(
            listOf(Rect(10, 20, 300, 80), Rect(5, 90, 200, 150)),
            parseScrollableRects("[[10,20,300,80],[5,90,200,150]]"),
        )
    }

    @Test
    fun malformed_json_yields_no_rects() {
        assertTrue(parseScrollableRects("not json").isEmpty())
        assertTrue(parseScrollableRects(null).isEmpty())
        assertTrue(parseScrollableRects("").isEmpty())
    }

    @Test
    fun skips_entries_that_are_not_quadruples() {
        assertEquals(
            listOf(Rect(1, 2, 3, 4)),
            parseScrollableRects("[[1,2,3,4],[7,8],\"x\"]"),
        )
    }
}
