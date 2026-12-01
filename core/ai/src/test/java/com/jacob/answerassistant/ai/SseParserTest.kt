package com.jacob.answerassistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SseParserTest {

    private val parser = SseParser()

    @Test
    fun parses_content_delta() {
        assertEquals(
            listOf<SseEvent>(SseEvent.Data("""{"choices":[{"delta":{"content":"B"}}]}""")),
            parser.feed("""data: {"choices":[{"delta":{"content":"B"}}]}"""),
        )
    }

    @Test
    fun parses_reasoning_and_done() {
        assertEquals(
            listOf<SseEvent>(SseEvent.Data("""{"choices":[{"delta":{"reasoning_content":"先配方"}}]}""")),
            parser.feed("""data: {"choices":[{"delta":{"reasoning_content":"先配方"}}]}"""),
        )
        assertEquals(listOf(SseEvent.Done), parser.feed("data: [DONE]"))
    }

    @Test
    fun ignores_blank_comment_and_other_fields() {
        assertTrue(parser.feed("").isEmpty())
        assertTrue(parser.feed("   ").isEmpty())
        assertTrue(parser.feed(": keep-alive").isEmpty())
        assertTrue(parser.feed("event: message").isEmpty())
        assertTrue(parser.feed("id: 42").isEmpty())
        assertTrue(parser.feed("retry: 1000").isEmpty())
    }

    @Test
    fun handles_crlf_and_missing_space_after_colon() {
        assertEquals(listOf(SseEvent.Data("{}")), parser.feed("data:{}\r"))
        assertEquals(listOf(SseEvent.Data("{}")), parser.feed("data:   {}  "))
    }

    @Test
    fun ignores_empty_data_payload() {
        assertTrue(parser.feed("data:").isEmpty())
        assertTrue(parser.feed("data:   ").isEmpty())
    }
}
