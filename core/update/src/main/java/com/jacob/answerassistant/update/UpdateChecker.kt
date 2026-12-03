package com.jacob.answerassistant.update

import java.io.IOException
import java.util.concurrent.TimeUnit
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

/**
 * Reads the latest GitHub release for the app. This module owns its own client: the AI client
 * disables redirects, while GitHub must be allowed to redirect, and update traffic must not
 * share the streaming client's timeouts.
 */
class UpdateChecker(
    private val httpClient: OkHttpClient = createHttpClient(),
    private val currentVersion: String,
    private val releasesUrl: String = DEFAULT_RELEASES_URL,
) {

    sealed interface Result {
        data object UpToDate : Result

        data class Available(val info: UpdateInfo) : Result

        data class Failure(val kind: FailureKind, val message: String) : Result
    }

    enum class FailureKind { NETWORK, RATE_LIMIT, SERVER, INVALID_RESPONSE }

    /** Latest release lookup; network work runs off the caller's thread. */
    suspend fun check(): Result = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(releasesUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AnswerAssistant/$currentVersion")
            .get()
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                if (response.code == 403 || response.code == 429) {
                    val kind = if (response.code == 429 || isRateLimited(response)) {
                        FailureKind.RATE_LIMIT
                    } else {
                        FailureKind.SERVER
                    }
                    return@withContext Result.Failure(kind, "HTTP ${response.code}")
                }
                if (!response.isSuccessful) {
                    return@withContext Result.Failure(
                        FailureKind.SERVER,
                        "HTTP ${response.code}",
                    )
                }
                val body = response.body?.string()
                    ?: return@withContext Result.Failure(
                        FailureKind.INVALID_RESPONSE,
                        "Empty response",
                    )
                parse(body)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            Result.Failure(FailureKind.NETWORK, error.message ?: "Network error")
        } catch (error: Exception) {
            Result.Failure(
                FailureKind.INVALID_RESPONSE,
                error.message ?: "Malformed response",
            )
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

        /** Redirects stay enabled: the releases API may answer with a redirect. */
        fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
