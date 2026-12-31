package com.jacob.answerassistant.update

import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.coroutines.resume
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

/**
 * Reads the latest GitHub and Gitee releases with an isolated HTTP client. If the GitHub API
 * fails, its Atom feed can still supply a tag. Both hosts publish the same signed asset using
 * the stable name `answer-assistant-<version>.apk`.
 */
class UpdateChecker(
    private val httpClient: OkHttpClient = createHttpClient(),
    private val currentVersion: String,
    private val releasesUrl: String = DEFAULT_RELEASES_URL,
    private val feedUrl: String = DEFAULT_FEED_URL,
    private val mirrorUrl: String? = DEFAULT_GITEE_URL,
    private val fallbackApkUrlFor: (String) -> String = ::fallbackApkUrl,
) {

    sealed interface Result {
        data object UpToDate : Result

        data class Available(val info: UpdateInfo) : Result

        data class Failure(val kind: FailureKind, val message: String) : Result
    }

    enum class FailureKind { NETWORK, RATE_LIMIT, SERVER, INVALID_RESPONSE }

    /** Prefer the fastest usable source, giving its peer time to report a newer version. */
    suspend fun check(): Result = coroutineScope {
        val url = mirrorUrl ?: return@coroutineScope checkGitHub()
        val github = async { checkGitHub() }
        val gitee = async { fetch(url, "application/json") { parse(it, mirror = true) } }
        val mirrorFirst = select {
            github.onAwait { false }
            gitee.onAwait { true }
        }
        val fast = if (mirrorFirst) gitee.await() else github.await()
        val peer = if (mirrorFirst) github else gitee
        val other = when (fast) {
            is Result.Failure -> peer.await()
            else -> withTimeoutOrNull(if (fast is Result.Available) 1200L else 3500L) { peer.await() }
        }
        peer.cancel()
        if (mirrorFirst) choose(other, fast, true) else choose(fast, other, false)
    }

    private suspend fun checkGitHub(): Result {
        val primary = fetch(releasesUrl, "application/vnd.github+json") { parse(it) }
        if (primary !is Result.Failure) return primary
        return fetch(feedUrl, "application/atom+xml", ::parseFeed).takeUnless { it is Result.Failure } ?: primary
    }

    private fun choose(primary: Result?, mirror: Result?, mirrorFirst: Boolean): Result {
        val gh = (primary as? Result.Available)?.info
        val ge = (mirror as? Result.Available)?.info
        if (gh == null && ge == null) {
            if (primary == Result.UpToDate || mirror == Result.UpToDate) return Result.UpToDate
            return primary ?: mirror ?: invalid("No available source")
        }
        val preferred = when {
            gh == null -> checkNotNull(ge)
            ge == null -> gh
            gh.versionName != ge.versionName ->
                if (compareVersions(gh.versionName, ge.versionName)!! >= 0) gh else ge
            gh.sha256 != null && !gh.sha256.equals(ge.sha256, ignoreCase = true) ->
                return Result.Available(gh)
            else -> gh.copy(
                apkUrl = if (mirrorFirst) ge.apkUrl else gh.apkUrl,
                apkSize = gh.apkSize.takeIf { it > 0 } ?: ge.apkSize,
                sha256 = gh.sha256 ?: ge.sha256,
                releaseNotes = gh.releaseNotes.ifEmpty { ge.releaseNotes },
            )
        }
        val version = preferred.versionName
        val alternate = if (preferred.apkUrl == giteeApkUrl(version)) {
            fallbackApkUrlFor(version)
        } else {
            giteeApkUrl(version)
        }
        return Result.Available(preferred.copy(alternateApkUrl = alternate))
    }

    /** Cancellation must also stop the socket when the faster source already answered. */
    private suspend fun fetch(url: String, accept: String, parse: (String) -> Result): Result =
        suspendCancellableCoroutine { continuation ->
            val request = Request.Builder()
                .url(url)
                .header("Accept", accept)
                .header("User-Agent", "AnswerAssistant/$currentVersion")
                .build()
            val call = httpClient.newCall(request)
            call.timeout().timeout(10, TimeUnit.SECONDS)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resume(Result.Failure(FailureKind.NETWORK, e.message ?: "Network error"))
                }

                override fun onResponse(call: Call, response: Response) {
                    val outcome = try {
                        response.use { parseResponse(it, parse) }
                    } catch (error: IOException) {
                        Result.Failure(FailureKind.NETWORK, error.message ?: "Network error")
                    } catch (error: Exception) {
                        invalid(error.message ?: "Malformed response")
                    }
                    continuation.resume(outcome)
                }
            })
        }

    private fun parseResponse(response: Response, parse: (String) -> Result): Result {
        if (!response.isSuccessful) {
            val kind = if (response.code == 429 || (response.code == 403 && isRateLimited(response))) {
                FailureKind.RATE_LIMIT
            } else {
                FailureKind.SERVER
            }
            return Result.Failure(kind, "HTTP ${response.code}")
        }
        val body = response.body ?: return invalid("Empty response")
        val source = body.source()
        if (source.request(2_000_001L)) return invalid("Response too large")
        return parse(body.string())
    }

    private fun parse(body: String, mirror: Boolean = false): Result {
        val root = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return invalid("Response is not a JSON object")

        val tag = root.string("tag_name")?.trim()
            ?: return invalid("Missing tag_name")
        if ((root["prerelease"] as? JsonPrimitive)?.booleanOrNull == true ||
            (root["draft"] as? JsonPrimitive)?.booleanOrNull == true || !releaseTag.matches(tag)
        ) return invalid("Not a stable release")
        val comparison = compareVersions(tag, currentVersion)
            ?: return invalid("Unparsable version: $tag")
        if (comparison <= 0) return Result.UpToDate

        val version = tag.removePrefix("v").removePrefix("V")
        val expectedUrl = if (mirror) giteeApkUrl(version) else fallbackApkUrlFor(version)
        val apk = (root["assets"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { asset ->
                if (mirrorUrl != null) {
                    asset.string("name") == "answer-assistant-$version.apk" &&
                        asset.string("browser_download_url") == expectedUrl
                } else {
                    asset.string("name")?.endsWith(".apk", ignoreCase = true) == true &&
                        asset.string("browser_download_url") != null
                }
            }
            ?: return invalid("Release has no downloadable APK asset")

        val notes = root.string("body").orEmpty()
        val published = checksumFooter.find(notes)?.groupValues?.get(1)
        // Gitee omits the asset digest. Require the footer we publish with the same APK.
        val digest = if (mirror) published ?: return invalid("Missing mirror checksum")
        else apk.string("digest")?.removePrefix("sha256:")?.takeIf { it.isNotBlank() } ?: published
        if (mirrorUrl != null && digest != null && !checksum.matches(digest)) return invalid("Invalid digest")
        return Result.Available(
            UpdateInfo(
                versionName = version,
                releaseNotes = checksumFooter.replace(notes, "").trim(),
                apkUrl = apk.string("browser_download_url")!!,
                apkSize = (apk["size"] as? JsonPrimitive)?.longOrNull ?: 0L,
                sha256 = digest?.lowercase(),
            ),
        )
    }

    private fun parseFeed(body: String): Result {
        val entry = try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                // The feed is a small public document; refuse doctypes outright.
                runCatching {
                    setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                }
            }
            val builder = factory.newDocumentBuilder().apply {
                // Keep malformed documents from printing a stack trace to stderr.
                setErrorHandler(object : DefaultHandler() {
                    override fun fatalError(error: SAXParseException): Unit = throw error
                })
            }
            val document = builder.parse(InputSource(StringReader(body)))
            val entries = document.getElementsByTagName("entry")
            if (entries.length == 0) return invalid("Feed has no releases")
            entries.item(0) as? Element ?: return invalid("Feed entry is malformed")
        } catch (_: Exception) {
            return invalid("Feed is not valid Atom")
        }

        val tag = entry.getElementsByTagName("title").item(0)
            ?.textContent
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return invalid("Feed entry has no title")
        if (!releaseTag.matches(tag)) return invalid("Not a stable release")
        val comparison = compareVersions(tag, currentVersion)
            ?: return invalid("Unparsable version: $tag")
        if (comparison <= 0) return Result.UpToDate

        val versionName = tag.removePrefix("v").removePrefix("V")
        val notes = htmlToPlainText(entry.getElementsByTagName("content").item(0)?.textContent.orEmpty())
        return Result.Available(
            UpdateInfo(
                versionName = versionName,
                releaseNotes = checksumFooter.replace(notes, "").trim(),
                apkUrl = fallbackApkUrlFor(versionName),
                apkSize = 0L,
                sha256 = checksumFooter.find(notes)?.groupValues?.get(1)?.lowercase(),
            ),
        )
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun invalid(message: String) =
        Result.Failure(FailureKind.INVALID_RESPONSE, message)

    private fun isRateLimited(response: Response): Boolean =
        response.header("x-ratelimit-remaining")?.trim() == "0" ||
            response.header("Retry-After") != null

    companion object {
        private val releaseTag = Regex("""[vV]?[0-9]+\.[0-9]+\.[0-9]+""")
        private val checksum = Regex("""[a-fA-F0-9]{64}""")
        private val checksumFooter = Regex("""(?im)^SHA-?256:[ \t]*([a-f0-9]{64})\s*\z""")

        const val DEFAULT_GITEE_URL =
            "https://gitee.com/api/v5/repos/jacobhu0723/answer-assistant/releases/latest"

        fun giteeApkUrl(versionName: String): String =
            "https://gitee.com/jacobhu0723/answer-assistant/releases/download/v$versionName/answer-assistant-$versionName.apk"

        const val DEFAULT_RELEASES_URL =
            "https://api.github.com/repos/JacobHu0723/answer-assistant/releases/latest"

        const val DEFAULT_FEED_URL =
            "https://github.com/JacobHu0723/answer-assistant/releases.atom"

        const val DEFAULT_DOWNLOAD_BASE =
            "https://github.com/JacobHu0723/answer-assistant/releases/download"

        /** APK URL derived from a release tag when the API is unavailable. */
        fun fallbackApkUrl(versionName: String): String =
            "$DEFAULT_DOWNLOAD_BASE/v$versionName/answer-assistant-$versionName.apk"

        /** Redirects stay enabled: the releases API may answer with a redirect. */
        fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }
}

/**
 * Converts the release-note HTML that the Atom feed carries into the plain text shown in the
 * update dialog. Only the handful of tags used by GitHub release notes are handled.
 */
internal fun htmlToPlainText(html: String): String = html
    .replace(Regex("(?i)<br\\s*/?>"), "\n")
    .replace(Regex("(?i)</(?:p|div|li|h[1-6]|tr|ul|ol)>"), "\n")
    .replace(Regex("<[^>]*>"), "")
    .replace("&nbsp;", " ")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace("&amp;", "&")
    .replace(Regex("[ \\t]+\\n"), "\n")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trim()
