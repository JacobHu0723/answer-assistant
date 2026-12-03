package com.jacob.answerassistant.update

import java.io.IOException
import java.io.StringReader
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

/**
 * Reads the latest GitHub release for the app. This module owns its own client: the AI client
 * disables redirects, while GitHub must be allowed to redirect, and update traffic must not
 * share the streaming client's timeouts.
 *
 * The REST API is tried first. It is rate limited per IP (60 requests an hour for anonymous
 * callers), and shared or translated connections can exhaust that quota; in that case the public
 * releases Atom feed is used, which is not rate limited. The feed does not list assets, so the
 * fallback derives the download URL from the release tag: releases must publish their APK as
 * `answer-assistant-<version>.apk`.
 */
class UpdateChecker(
    private val httpClient: OkHttpClient = createHttpClient(),
    private val currentVersion: String,
    private val releasesUrl: String = DEFAULT_RELEASES_URL,
    private val feedUrl: String = DEFAULT_FEED_URL,
    private val fallbackApkUrlFor: (String) -> String = ::fallbackApkUrl,
) {

    sealed interface Result {
        data object UpToDate : Result

        data class Available(val info: UpdateInfo) : Result

        data class Failure(val kind: FailureKind, val message: String) : Result
    }

    enum class FailureKind { NETWORK, RATE_LIMIT, SERVER, INVALID_RESPONSE }

    /**
     * Latest release lookup; network work runs off the caller's thread. A failed API request is
     * retried once against the Atom feed; when both fail the API failure is reported.
     */
    suspend fun check(): Result = withContext(Dispatchers.IO) {
        val primary = checkApi()
        if (primary !is Result.Failure) return@withContext primary
        checkFeed().takeUnless { it is Result.Failure } ?: primary
    }

    private fun checkApi(): Result = fetch(releasesUrl, "application/vnd.github+json") { body ->
        parse(body)
    }

    private fun checkFeed(): Result = fetch(feedUrl, "application/atom+xml") { body ->
        parseFeed(body)
    }

    /**
     * Performs one GET and maps transport/status failures. [parse] runs only for a 2xx body.
     */
    private fun fetch(url: String, accept: String, parse: (String) -> Result): Result {
        val request = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("User-Agent", "AnswerAssistant/$currentVersion")
            .get()
            .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 403 || response.code == 429) {
                    val kind = if (response.code == 429 || isRateLimited(response)) {
                        FailureKind.RATE_LIMIT
                    } else {
                        FailureKind.SERVER
                    }
                    return Result.Failure(kind, "HTTP ${response.code}")
                }
                if (!response.isSuccessful) {
                    return Result.Failure(FailureKind.SERVER, "HTTP ${response.code}")
                }
                val body = response.body?.string()
                    ?: return invalid("Empty response")
                parse(body)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            Result.Failure(FailureKind.NETWORK, error.message ?: "Network error")
        } catch (error: Exception) {
            invalid(error.message ?: "Malformed response")
        }
    }

    private fun parse(body: String): Result {
        val root = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return invalid("Response is not a JSON object")

        val tag = root.string("tag_name")?.trim()
            ?: return invalid("Missing tag_name")
        val comparison = compareVersions(tag, currentVersion)
            ?: return invalid("Unparsable version: $tag")
        if (comparison <= 0) return Result.UpToDate

        val apk = (root["assets"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { asset ->
                asset.string("name")?.endsWith(".apk", ignoreCase = true) == true &&
                    asset.string("browser_download_url") != null
            }
            ?: return invalid("Release has no downloadable APK asset")

        return Result.Available(
            UpdateInfo(
                versionName = tag.removePrefix("v").removePrefix("V"),
                releaseNotes = root.string("body").orEmpty(),
                apkUrl = apk.string("browser_download_url")!!,
                apkSize = (apk["size"] as? JsonPrimitive)?.longOrNull ?: 0L,
                sha256 = apk.string("digest")
                    ?.removePrefix("sha256:")
                    ?.takeIf { it.isNotBlank() },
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
        val comparison = compareVersions(tag, currentVersion)
            ?: return invalid("Unparsable version: $tag")
        if (comparison <= 0) return Result.UpToDate

        val versionName = tag.removePrefix("v").removePrefix("V")
        val notes = entry.getElementsByTagName("content").item(0)?.textContent.orEmpty()
        return Result.Available(
            UpdateInfo(
                versionName = versionName,
                releaseNotes = htmlToPlainText(notes),
                apkUrl = fallbackApkUrlFor(versionName),
                apkSize = 0L,
                sha256 = null,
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
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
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
