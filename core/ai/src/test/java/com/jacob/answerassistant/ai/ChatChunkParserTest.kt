package com.jacob.answerassistant.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatChunkParserTest {

    private val parser = ChatChunkParser()

    @Test
    fun parses_content_delta() {
        assertEquals(
            ChatStreamEvent.Content("B"),
            parser.parse("""{"choices":[{"delta":{"content":"B"}}]}"""),
        )
    }

    @Test
    fun parses_reasoning_content_delta() {
        assertEquals(
            ChatStreamEvent.Reasoning("先配方"),
            parser.parse("""{"choices":[{"delta":{"reasoning_content":"先配方"}}]}"""),
        )
    }

    @Test
    fun parses_reasoning_fallback_field() {
        assertEquals(
            ChatStreamEvent.Reasoning("思考"),
            parser.parse("""{"choices":[{"delta":{"reasoning":"思考"}}]}"""),
        )
    }

    @Test
    fun returns_done_for_done_marker() {
        assertEquals(ChatStreamEvent.Done, parser.parse("[DONE]"))
    }

    @Test
    fun returns_null_when_delta_has_no_text() {
        assertNull(parser.parse("""{"choices":[{"delta":{}}]}"""))
        assertNull(parser.parse("""{"choices":[{"delta":{"content":""}}]}"""))
        assertNull(parser.parse("""{"choices":[]}"""))
        assertNull(parser.parse("{}"))
    }

    @Test
    fun ignores_unknown_fields() {
        assertEquals(
            ChatStreamEvent.Content("好"),
            parser.parse(
                """{"id":"x","object":"chat.completion.chunk","choices":[{"index":0,""" +
                    """"finish_reason":null,"delta":{"role":"assistant","content":"好"}}]}""",
            ),
        )
    }

    @Test
    fun returns_null_for_invalid_json() {
        assertNull(parser.parse("not-json"))
        assertNull(parser.parse("""{"choices":""" ))
    }
}
