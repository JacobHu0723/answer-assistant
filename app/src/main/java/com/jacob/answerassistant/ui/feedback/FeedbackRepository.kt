package com.jacob.answerassistant.ui.feedback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import com.jacob.answerassistant.image.AlbumImageDecoder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONException
import org.json.JSONObject

enum class FeedbackKind(val wire: String, val label: String, val hint: String) {
    Bug("bug", "问题", "哪里出了问题？描述操作步骤和实际结果…"),
    Idea("idea", "建议", "你希望增加或改进什么功能？"),
    Other("other", "其他", "想告诉我们什么？"),
}

data class FeedbackReceipt(val number: Long, val kind: FeedbackKind, val time: Long) {
    val link get() = "https://github.com/JacobHu0723/answer-assistant/issues/$number"
}

data class FeedbackPost(
    val id: String,
    val kind: FeedbackKind,
    val text: String,
    val device: String?,
    val image: ByteArray?,
    val proof: String,
) {
    override fun toString() = "FeedbackPost(kind=$kind)"
}

internal class FeedbackFailure(val code: Int, val stage: String? = null) : IOException()

private const val FEEDBACK_URL = "https://answer-assistant-feedback.pages.dev/feedback"
private const val LEGACY_URL = "https://answer-assistant-feedback.jacobhu0723.workers.dev/feedback"

/** A second route is safe only while no part of the upload could have reached the server. */
private class FeedbackUpload(private val form: MultipartBody) : RequestBody() {
    var started = false
        private set

    override fun contentType() = form.contentType()
    override fun contentLength() = form.contentLength()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) {
        started = true
        form.writeTo(sink)
    }
}

/** Separate client: never inherit model credentials, cookies, headers or destination URLs. */
internal class FeedbackClient(
    private val endpoint: String = FEEDBACK_URL,
    private val fallbackEndpoint: String? = if (endpoint == FEEDBACK_URL) LEGACY_URL else null,
) {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(7, TimeUnit.SECONDS).writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()

    fun send(post: FeedbackPost): Long {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("id", post.id)
            .addFormDataPart("kind", post.kind.wire)
            .addFormDataPart("text", post.text.trim())
            .addFormDataPart("public", "yes")
        post.device?.let { body.addFormDataPart("device", it) }
        post.image?.let { body.addFormDataPart("image", "feedback.jpg", it.toRequestBody("image/jpeg".toMediaType())) }
        val upload = FeedbackUpload(body.build())
        return try {
            submit(endpoint, upload, post.proof)
        } catch (failure: IOException) {
            if (fallbackEndpoint == null || upload.started || failure is FeedbackFailure) throw failure
            submit(fallbackEndpoint, upload, post.proof)
        }
    }

    private fun submit(url: String, upload: FeedbackUpload, proof: String): Long {
        val request = Request.Builder().url(url).post(upload)
            .header("CF-Turnstile-Response", proof).build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val stage = if (response.code in setOf(403, 502, 503)) {
                    runCatching { JSONObject(response.peekBody(1024).string()).optString("stage") }
                        .getOrNull()?.takeIf { it in setOf("attachment", "issue", "authentication", "verification") }
                } else null
                throw FeedbackFailure(response.code, stage)
            }
            val number = try {
                JSONObject(response.peekBody(1024).string()).optLong("number")
            } catch (_: JSONException) {
                throw IOException("Invalid receipt")
            }
            if (number <= 0) throw IOException("Missing receipt")
            number
        }
    }
}

/** Normalize transparent and wide-gamut input before dropping the JPEG colour profile. */
internal fun feedbackJpeg(bitmap: Bitmap): ByteArray {
    val pixels = if (bitmap.hasAlpha() || bitmap.colorSpace?.isSrgb != true) {
        Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
            val canvas = Canvas(it)
            canvas.drawColor(Color.WHITE)
            canvas.drawBitmap(bitmap, 0f, 0f, null)
        }
    } else bitmap
    try {
        val output = ByteArrayOutputStream()
        for (quality in listOf(88, 76, 62, 48, 32)) {
            output.reset()
            if (!pixels.compress(Bitmap.CompressFormat.JPEG, quality, output)) break
            if (output.size() in 1..1_000_000) return stripEncoderMetadata(output.toByteArray())
        }
        throw IOException("Image too large")
    } finally {
        if (pixels !== bitmap) pixels.recycle()
    }
}

/** Skia adds an ICC APP2 segment even for sRGB. Keep JFIF and the actual JPEG stream. */
private fun stripEncoderMetadata(jpeg: ByteArray): ByteArray {
    fun byte(i: Int) = jpeg[i].toInt() and 255
    if (jpeg.size < 4 || byte(0) != 255 || byte(1) != 0xd8) throw IOException("Invalid JPEG")
    var read = 2
    var write = 2
    while (read + 4 <= jpeg.size && byte(read) == 255) {
        val marker = byte(read + 1)
        if (marker == 0xda) {
            if (read == write) return jpeg
            jpeg.copyInto(jpeg, write, read)
            return jpeg.copyOf(write + jpeg.size - read)
        }
        val length = 256 * byte(read + 2) + byte(read + 3)
        val end = read + 2 + length
        if (length < 2 || end > jpeg.size) break
        if (marker !in 0xe1..0xef && marker != 0xfe) {
            if (read != write) jpeg.copyInto(jpeg, write, read, end)
            write += end - read
        }
        read = end
    }
    throw IOException("Truncated JPEG")
}

class FeedbackRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val decoder: AlbumImageDecoder,
) {
    private val preferences = context.getSharedPreferences("feedback_receipts", Context.MODE_PRIVATE)
    private val client = FeedbackClient()

    fun history(): List<FeedbackReceipt> =
        preferences.getString("items", "").orEmpty().lineSequence().mapNotNull { line ->
            val fields = line.split(':')
            if (fields.size != 3) return@mapNotNull null
            FeedbackReceipt(
                fields[0].toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null,
                FeedbackKind.entries.find { it.wire == fields[1] } ?: return@mapNotNull null,
                fields[2].toLongOrNull() ?: return@mapNotNull null,
            )
        }.toList()

    suspend fun prepare(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val bitmap = decoder.decode(uri, 1600) ?: throw IOException("Image unavailable")
        try {
            feedbackJpeg(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun send(post: FeedbackPost): FeedbackReceipt = withContext(Dispatchers.IO) {
        val number = client.send(post)
        val item = FeedbackReceipt(number, post.kind, System.currentTimeMillis())
        val updated = (listOf(item) + history()).distinctBy { it.number }.take(100)
        preferences.edit().putString("items", updated.joinToString("\n") {
            "${it.number}:${it.kind.wire}:${it.time}"
        }).apply()
        item
    }
}
