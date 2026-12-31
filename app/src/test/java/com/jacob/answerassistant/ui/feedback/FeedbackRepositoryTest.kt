package com.jacob.answerassistant.ui.feedback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.image.AlbumImageDecoder
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeedbackRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val draft = FeedbackPost(
        UUID.randomUUID().toString(), FeedbackKind.Idea, "  建议保留深色模式  ", null, null, "opaque-test-proof",
    )

    @Test
    fun text_only_contains_no_credentials_no_device_no_file_and_uses_only_the_issue_number() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(201).setBody("""{"number":42,"url":"https://invalid.example/"}"""))
            val client = FeedbackClient(server.url("/feedback").toString())
            val number = client.send(draft)
            assertThat(number).isEqualTo(42L)
            assertThat(FeedbackReceipt(number, draft.kind, 0L).link)
                .isEqualTo("https://github.com/JacobHu0723/answer-assistant/issues/42")
            val req = server.takeRequest()
            assertThat(req.method).isEqualTo("POST")
            assertThat(req.path).isEqualTo("/feedback")
            assertThat(req.getHeader("Authorization")).isNull()
            assertThat(req.getHeader("Cookie")).isNull()
            assertThat(req.getHeader("CF-Turnstile-Response")).isEqualTo("opaque-test-proof")
            assertThat(req.getHeader("Content-Type")).startsWith("multipart/form-data;")
            val payload = req.body.readUtf8()
            assertThat(payload).doesNotContain("opaque-test-proof")
            assertThat(draft.toString()).doesNotContain("opaque-test-proof")
            assertThat(payload).contains(draft.id)
            assertThat(payload).contains("\r\n\r\n建议保留深色模式\r\n")
            assertThat(payload).contains("\r\n\r\nidea\r\n")
            assertThat(payload).contains("\r\n\r\nyes\r\n")
            assertThat(payload).doesNotContain("name=\"device\"")
            assertThat(payload).doesNotContain("filename")
        }
    }

    @Test
    fun unreachable_host_can_use_the_second_route_before_sending_any_body() {
        val refused = MockWebServer().use { it.url("/feedback").toString() }
        MockWebServer().use { backup ->
            backup.enqueue(MockResponse().setResponseCode(201).setBody("""{"number":23}"""))
            val client = FeedbackClient(refused, backup.url("/feedback").toString())
            assertThat(client.send(draft)).isEqualTo(23L)
            assertThat(backup.requestCount).isEqualTo(1)
            assertThat(backup.takeRequest().body.readUtf8()).contains(draft.id)
        }
    }

    @Test
    fun a_response_or_a_lost_receipt_never_sends_the_photo_to_another_endpoint() {
        MockWebServer().use { primary ->
            MockWebServer().use { backup ->
                backup.enqueue(MockResponse().setResponseCode(201).setBody("""{"number":24}"""))
                val client = FeedbackClient(primary.url("/feedback").toString(), backup.url("/feedback").toString())
                primary.enqueue(MockResponse().setBody("""{"stage":"attachment"}""").setResponseCode(502))
                primary.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
                val photo = draft.copy(image = byteArrayOf(42, 12))
                val failure = assertThrows(FeedbackFailure::class.java) { client.send(photo) }
                assertThat(failure.code).isEqualTo(502)
                assertThat(failure.stage).isEqualTo("attachment")
                assertThrows(IOException::class.java) { client.send(photo) }
                assertThat(primary.requestCount).isEqualTo(2)
                assertThat(backup.requestCount).isEqualTo(0)
            }
        }
    }

    @Test
    fun expired_challenge_is_distinct_from_a_network_block_and_does_not_replay() {
        MockWebServer().use { server ->
            val client = FeedbackClient(server.url("/feedback").toString())
            for (code in listOf(403,503)) {
                server.enqueue(MockResponse().setResponseCode(code).setBody("""{"stage":"verification"}"""))
                assertThat(assertThrows(FeedbackFailure::class.java) { client.send(draft) }.stage)
                    .isEqualTo("verification")
            }
            assertThat(server.requestCount).isEqualTo(2)
        }
    }

    @Test
    fun rejects_redirects_rate_limits_and_invalid_receipts_without_following_or_resending() {
        MockWebServer().use { server ->
            val client = FeedbackClient(server.url("/feedback").toString())
            server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", server.url("/other")))
            server.enqueue(MockResponse().setResponseCode(429))
            server.enqueue(MockResponse().setBody("""{"number":-1}"""))
            for (code in listOf(307, 429)) {
                assertThat(assertThrows(FeedbackFailure::class.java) { client.send(draft) }.code).isEqualTo(code)
            }
            assertThrows(IOException::class.java) { client.send(draft) }
            assertThat(server.requestCount).isEqualTo(3)
            repeat(3) { assertThat(server.takeRequest().path).isEqualTo("/feedback") }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun android_jpeg_is_bounded_metadata_free_and_uses_a_fixed_filename() {
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(244, 161, 192))
        val input = Uri.parse("content://gallery/private-filename.png")
        val decoder = object : AlbumImageDecoder {
            override suspend fun decode(uri: Uri, maxLongSide: Int): Bitmap {
                assertThat(uri).isEqualTo(input)
                assertThat(maxLongSide).isEqualTo(1600)
                return bitmap
            }
        }
        val jpeg = runBlocking { FeedbackRepository(context, decoder).prepare(input) }
        assertThat(bitmap.isRecycled).isTrue()
        assertThat(jpeg.size).isIn(1..1_000_000)
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertThat(decoded.width).isEqualTo(640)
        assertThat(decoded.height).isEqualTo(480)
        assertThat(jpeg.toString(Charsets.ISO_8859_1)).doesNotContain("Exif")
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"number":7}"""))
            val client = FeedbackClient(server.url("/feedback").toString())
            val post = draft.copy(device = "Android 14 · test", image = jpeg)
            assertThat(client.send(post)).isEqualTo(7L)
            val req = server.takeRequest()
            val bytes = req.body.readByteArray()
            val body = bytes.toString(Charsets.UTF_8)
            assertThat(body).contains("filename=\"feedback.jpg\"")
            assertThat(body).contains("image/jpeg")
            assertThat(body).contains("Android 14 · test")
            assertThat(body).doesNotContain("private-filename")
            assertThat(req.getHeader("Content-Length")!!.toLong()).isEqualTo(bytes.size.toLong())
            // Optional cross-runtime fixture. It contains only the synthetic solid bitmap above.
            if (System.getenv("FEEDBACK_TEST_PREVIEWS") == "1") {
                val out = File("build/feedback-test").apply { mkdirs() }
                File(out, "android.multipart").writeBytes(bytes)
                File(out, "content-type.txt").writeText(req.getHeader("Content-Type")!!)
            }
        }
        assertThat(jpeg.toString(Charsets.ISO_8859_1)).doesNotContain("ICC_PROFILE")
    }

    @Test
    fun corrupt_receipts_are_ignored_and_never_supply_an_external_link() {
        val prefs = context.getSharedPreferences("feedback_receipts", Context.MODE_PRIVATE)
        prefs.edit().putString("items", "22:bug:123\n-1:idea:88\nmissing\nhttp:other:99\n1:x:20").commit()
        val repository = FeedbackRepository(context, object : AlbumImageDecoder {
            override suspend fun decode(uri: Uri, maxLongSide: Int): Bitmap? = null
        })
        assertThat(repository.history()).containsExactly(FeedbackReceipt(22, FeedbackKind.Bug, 123))
    }
}
