package com.jacob.answerassistant.ai

import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiCompatibleClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OpenAiCompatibleClient

    private val question = listOf(ChatMessage(role = "user", content = "选什么"))

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OpenAiCompatibleClient(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    // ----- streaming -----

    private fun streamEvents(vararg chunks: String): List<ChatStreamEvent> = runBlocking {
        server.enqueue(sseResponse(*chunks))
        client.stream(deepSeekAt(server), "sk-x", question, false).toList()
    }

    @Test
    fun eof_after_partial_content_is_not_success() {
        val events = streamEvents("""{"choices":[{"delta":{"content":"半截"}}]}""")
        assertEquals(ChatStreamEvent.Content("半截"), events.first())
        assertEquals(2, events.size)
        assertEquals(AiErrorKind.NETWORK, (events.last() as ChatStreamEvent.Failure).kind)
    }

    @Test
    fun length_preserves_final_delta_and_overrides_done() {
        val events = streamEvents("""{"choices":[{"delta":{"content":"末尾"},"finish_reason":"length"}]}""", DONE)
        assertEquals(ChatStreamEvent.Content("末尾"), events.first())
        assertEquals(2, events.size)
        assertTrue((events.last() as ChatStreamEvent.Failure).message.contains("上限"))
    }

    @Test
    fun error_inside_http_success_never_leaks_provider_text_or_emits_done() {
        val events = streamEvents(
            """{"choices":[{"delta":{"content":"一半"}}]}""",
            """{"error":{"message":"sensitive detail"}}""",
            DONE,
        )
        assertEquals(2, events.size)
        val failure = events.last() as ChatStreamEvent.Failure
        assertEquals(AiErrorKind.SERVER, failure.kind)
        assertTrue("sensitive" !in failure.message)
    }

    @Test
    fun stop_with_text_is_a_valid_terminator_without_done() {
        val events = streamEvents("""{"choices":[{"delta":{"content":"完整"},"finish_reason":"stop"}]}""")
        assertEquals(listOf(ChatStreamEvent.Content("完整"), ChatStreamEvent.Done), events)
    }

    @Test
    fun filtered_finish_cannot_be_reported_as_success() {
        val events = streamEvents("""{"choices":[{"finish_reason":"content_filter"}]}""", DONE)
        assertTrue(events.single() is ChatStreamEvent.Failure)
    }

    @Test
    fun streams_content_and_reasoning_then_done() = runBlocking {
        server.enqueue(
            sseResponse(
                """{"choices":[{"delta":{"reasoning_content":"先算"}}]}""",
                """{"choices":[{"delta":{"content":"B"}}]}""",
                DONE,
            ),
        )

        val events = client
            .stream(deepSeekAt(server), "sk-x", question, quickMode = false)
            .toList()

        assertEquals(
            listOf(
                ChatStreamEvent.Reasoning("先算"),
                ChatStreamEvent.Content("B"),
                ChatStreamEvent.Done,
            ),
            events,
        )
    }

    @Test
    fun sends_request_to_chat_completions_endpoint() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client.stream(deepSeekAt(server), "sk-x", question, quickMode = false).toList()

        val request = server.takeRequest()
        assertEquals("/chat/completions", request.path)
        assertEquals("text/event-stream", request.getHeader("Accept"))
        assertEquals("Bearer sk-x", request.getHeader("Authorization"))
    }

    @Test
    fun sends_common_fields() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client
            .stream(ProviderPresets.custom("X", server.url("/").toString(), "my-model"), "k", question, false)
            .toList()

        val root = requestBody()
        assertEquals("my-model", root["model"]!!.jsonPrimitive.content)
        assertEquals(true, root["stream"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(32_768, root["max_tokens"]!!.jsonPrimitive.int)
        assertEquals(1.0, root["temperature"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals(0.95, root["top_p"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals("user", root.messages().first()["role"]!!.jsonPrimitive.content)
        assertEquals("选什么", root.messages().first()["content"]!!.jsonPrimitive.content)
    }

    // ----- provider-specific request fields -----

    @Test
    fun deepseek_request_contains_image_detail() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client
            .stream(
                deepSeekAt(server),
                "sk-x",
                listOf(ChatMessage("user", "看图", imageBase64 = "AAAA")),
                quickMode = false,
            )
            .toList()

        val imageUrl = requestBody().imageUrl()
        assertEquals("high", imageUrl["detail"]!!.jsonPrimitive.content)
    }

    @Test
    fun deepseek_quick_mode_disables_thinking() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client.stream(deepSeekAt(server), "sk-x", question, quickMode = true).toList()

        val root = requestBody()
        assertEquals("disabled", thinkingType(root))
        assertNull(root["reasoning_effort"])
    }

    @Test
    fun deepseek_non_quick_mode_omits_thinking_and_reasoning_effort() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client.stream(deepSeekAt(server), "sk-x", question, quickMode = false).toList()

        val root = requestBody()
        assertNull(root["thinking"])
        assertNull(root["reasoning_effort"])
    }

    @Test
    fun bailian_quick_mode_uses_low_reasoning_effort() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client
            .stream(ProviderPresets.bailian.copy(baseUrl = baseUrl()), "sk-x", question, quickMode = true)
            .toList()

        val root = requestBody()
        assertEquals("low", root["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("enabled", thinkingType(root))
    }

    @Test
    fun zhipu_always_sends_enabled_thinking() = runBlocking {
        server.enqueue(sseResponse(DONE))
        client
            .stream(ProviderPresets.zhipu.copy(baseUrl = baseUrl()), "sk-x", question, quickMode = true)
            .toList()

        val quickRoot = requestBody()
        assertEquals("enabled", thinkingType(quickRoot))
        assertEquals("low", quickRoot["reasoning_effort"]!!.jsonPrimitive.content)

        server.enqueue(sseResponse(DONE))
        client
            .stream(ProviderPresets.zhipu.copy(baseUrl = baseUrl()), "sk-x", question, quickMode = false)
            .toList()

        val normalRoot = requestBody()
        assertEquals("enabled", thinkingType(normalRoot))
        assertEquals("high", normalRoot["reasoning_effort"]!!.jsonPrimitive.content)
    }

    @Test
    fun custom_provider_receives_only_common_fields() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client
            .stream(
                ProviderPresets.custom("X", baseUrl(), "my-model"),
                "sk-x",
                listOf(ChatMessage("user", "看图", imageBase64 = "AAAA")),
                quickMode = true,
            )
            .toList()

        val root = requestBody()
        assertEquals(
            setOf("model", "messages", "stream", "max_tokens", "temperature", "top_p"),
            root.keys,
        )
        val imageUrl = root.imageUrl()
        assertNull(imageUrl["detail"])
        assertTrue(root["messages"]!!.jsonArray.first().jsonObject["content"] is kotlinx.serialization.json.JsonArray)
    }

    // ----- image content shape -----

    @Test
    fun image_message_is_sent_as_text_and_image_parts() = runBlocking {
        server.enqueue(sseResponse(DONE))

        client
            .stream(
                ProviderPresets.custom("X", baseUrl(), "my-model"),
                "sk-x",
                listOf(ChatMessage("user", "这是什么", imageBase64 = "BBBB")),
                quickMode = false,
            )
            .toList()

        val parts = requestBody().messages().first()["content"]!!.jsonArray
        assertEquals(2, parts.size)

        val textPart = parts[0].jsonObject
        assertEquals("text", textPart["type"]!!.jsonPrimitive.content)
        assertEquals("这是什么", textPart["text"]!!.jsonPrimitive.content)

        val imagePart = parts[1].jsonObject
        assertEquals("image_url", imagePart["type"]!!.jsonPrimitive.content)
        val imageUrl = imagePart["image_url"]!!.jsonObject
        assertEquals("data:image/jpeg;base64,BBBB", imageUrl["url"]!!.jsonPrimitive.content)
    }

    // ----- error mapping -----

    @Test
    fun maps_http_status_codes() = runBlocking {
        val cases = listOf(
            401 to AiErrorKind.AUTH,
            403 to AiErrorKind.AUTH,
            429 to AiErrorKind.RATE_LIMIT,
            500 to AiErrorKind.SERVER,
            503 to AiErrorKind.SERVER,
            400 to AiErrorKind.UNKNOWN,
        )

        for ((code, kind) in cases) {
            server.enqueue(MockResponse().setResponseCode(code).setBody("""{"error":"x"}"""))

            val events = client.stream(deepSeekAt(server), "sk-x", question, false).toList()

            assertEquals("status $code", 1, events.size)
            val failure = events.single() as ChatStreamEvent.Failure
            assertEquals("status $code", kind, failure.kind)
            assertEquals("status $code", "HTTP $code", failure.message)
        }
    }

    @Test
    fun maps_io_errors_to_network() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val events = client.stream(deepSeekAt(server), "sk-x", question, false).toList()

        assertEquals(1, events.size)
        assertEquals(AiErrorKind.NETWORK, (events.single() as ChatStreamEvent.Failure).kind)
    }

    @Test
    fun cancellation_mid_stream_closes_call_without_failure() = runBlocking {
        ServerSocket(0).use { serverSocket ->
            val callCancelled = CountDownLatch(1)
            val socketClosed = CountDownLatch(1)
            val streamingClient = OpenAiCompatibleClient(
                OkHttpClient.Builder()
                    .eventListener(
                        object : EventListener() {
                            override fun canceled(call: Call) {
                                callCancelled.countDown()
                            }
                        },
                    )
                    .build(),
            )

            // A raw socket can hold the response body open, which MockWebServer's
            // KEEP_OPEN policy cannot (the client already sees the Content-Length EOF).
            val serverThread = thread(isDaemon = true, name = "held-sse-server") {
                try {
                    serverSocket.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader()
                        var line = reader.readLine()
                        while (line != null && line.isNotEmpty()) {
                            line = reader.readLine()
                        }

                        val chunk = "data: {\"choices\":[{\"delta\":{\"content\":\"B\"}}]}\n\n"
                        val out = socket.getOutputStream()
                        out.write(
                            (
                                "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: text/event-stream\r\n" +
                                    "Transfer-Encoding: chunked\r\n\r\n"
                                ).toByteArray(),
                        )
                        out.write(
                            "${Integer.toHexString(chunk.toByteArray().size)}\r\n$chunk\r\n".toByteArray(),
                        )
                        out.flush()

                        // Hold the stream open: no terminating chunk, no EOF.
                        while (reader.read() != -1) {
                            // Discard bytes until the client cancels and closes the socket.
                        }
                        socketClosed.countDown()
                    }
                } catch (_: IOException) {
                    // The client tearing down the connection is the expected outcome.
                    socketClosed.countDown()
                }
            }

            val config = ProviderPresets.custom(
                "X",
                "http://127.0.0.1:${serverSocket.localPort}",
                "m",
            )
            val events = mutableListOf<ChatStreamEvent>()
            val firstContent = CompletableDeferred<Unit>()
            val collector = launch {
                streamingClient.stream(config, "sk-x", question, quickMode = false).collect { event ->
                    events += event
                    if (event is ChatStreamEvent.Content) firstContent.complete(Unit)
                }
            }

            withTimeout(5_000) { firstContent.await() }
            collector.cancelAndJoin()

            assertEquals(listOf(ChatStreamEvent.Content("B")), events)
            assertTrue("client call should be canceled", callCancelled.await(5, TimeUnit.SECONDS))
            assertTrue("server socket should be closed", socketClosed.await(5, TimeUnit.SECONDS))
            serverThread.join(5_000)
        }
    }

    // ----- helpers -----

    @Test
    fun a_redirect_is_reported_and_the_request_is_not_replayed() = runBlocking {
        val production = OpenAiCompatibleClient(
            com.jacob.answerassistant.ai.di.AiModule.createHttpClient(),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(307)
                .addHeader("Location", server.url("/moved")),
        )
        // Present but must never be requested: following the redirect would replay the image POST.
        server.enqueue(sseResponse(DONE))

        val events = production
            .stream(deepSeekAt(server), "sk-x", question, quickMode = false)
            .toList()

        assertEquals(1, server.requestCount)
        assertEquals(1, events.size)
        assertTrue(events.single() is ChatStreamEvent.Failure)
    }

    private fun deepSeekAt(server: MockWebServer): ProviderConfig =
        ProviderPresets.deepSeek.copy(baseUrl = server.url("/").toString().trimEnd('/'))

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    private fun sseResponse(vararg dataPayloads: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "text/event-stream")
        .setBody(dataPayloads.joinToString(separator = "") { "data: $it\n\n" })

    private fun requestBody(): JsonObject {
        val recorded = server.takeRequest()
        return Json.parseToJsonElement(recorded.body.readUtf8()).jsonObject
    }

    private fun JsonObject.messages() = this["messages"]!!.jsonArray.map { it.jsonObject }

    private fun JsonObject.imageUrl() = this.messages()
        .first()["content"]!!
        .jsonArray[1]
        .jsonObject["image_url"]!!
        .jsonObject

    private fun thinkingType(root: JsonObject): String? =
        root["thinking"]?.jsonObject?.get("type")?.jsonPrimitive?.content

    private companion object {
        const val DONE = "[DONE]"
    }
}
