package com.jacob.answerassistant.update

import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

internal class InvalidUpdatePackage : IOException("Release APK failed validation")

private const val MAX_APK_BYTES = 150L * 1024 * 1024
private val versionPattern = Regex("""[0-9]+\.[0-9]+\.[0-9]+""")

/** Accept only this project's stable release links, including the exact version and asset name. */
internal fun isAllowedUpdateUrl(url: String, expectedVersion: String? = null): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val version = expectedVersion ?: uri.rawPath?.substringAfterLast("/v")
        ?.substringBefore("/") ?: return false
    if (!versionPattern.matches(version)) return false
    return uri == URI(UpdateChecker.fallbackApkUrl(version)) || uri == URI(UpdateChecker.giteeApkUrl(version))
}

/** Called on the IO dispatcher. Never report completion before validating the whole archive. */
internal suspend fun downloadRelease(
    client: OkHttpClient,
    info: UpdateInfo,
    openTarget: () -> OutputStream,
    checkArchive: () -> Boolean,
    onProgress: (Int) -> Unit,
) {
    val sources = listOfNotNull(info.apkUrl, info.alternateApkUrl)
        .distinct().filter { isAllowedUpdateUrl(it, info.versionName) }
    var lastFailure: IOException? = null
    for (url in sources) {
        currentCoroutineContext().ensureActive()
        onProgress(0)
        try {
            val request = Request.Builder().url(url).get().build()
            client.newCall(request).execute().use { response ->
                if (response.code != 200 || !response.request.isHttps) throw IOException("Invalid download")
                val body = response.body ?: throw IOException("Empty response")
                val length = body.contentLength()
                val total = info.apkSize.takeIf { it > 0 } ?: length
                if (total > MAX_APK_BYTES || length == 0L || (length > 0 && length != total) ||
                    body.contentType()?.type == "text"
                ) throw InvalidUpdatePackage()

                val digest = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                var progress = 0
                val input = body.byteStream()
                openTarget().use { out ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > MAX_APK_BYTES || (total > 0 && copied > total)) throw InvalidUpdatePackage()
                        digest.update(buffer, 0, count)
                        out.write(buffer, 0, count)
                        if (total > 0) {
                            val percent = (copied * 100 / total).toInt().coerceAtMost(99)
                            if (percent > progress) {
                                progress = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
                if (copied == 0L || (total > 0 && copied != total)) throw InvalidUpdatePackage()
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (info.sha256 != null && !actual.equals(info.sha256, ignoreCase = true)) {
                    throw InvalidUpdatePackage()
                }
            }
            currentCoroutineContext().ensureActive()
            if (!checkArchive()) throw InvalidUpdatePackage()
            onProgress(100)
            return
        } catch (error: IOException) {
            lastFailure = error
        }
    }
    throw lastFailure ?: InvalidUpdatePackage()
}
