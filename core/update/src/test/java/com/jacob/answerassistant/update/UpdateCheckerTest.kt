package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Before
import org.junit.Test

class UpdateCheckerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun checker(currentVersion: String = "0.1.0"): UpdateChecker = UpdateChecker(
        httpClient = OkHttpClient.Builder().followRedirects(true).build(),
        currentVersion = currentVersion,
        releasesUrl = server.url(RELEASES_PATH).toString(),
    )

    private fun enqueueJson(json: String, code: Int = 200) {
        server.enqueue(
            MockResponse()
                .setResponseCode(code)
                .setHeader("Content-Type", "application/json")
                .setBody(json),
        )
    }

    private fun releaseJson(
        tag: String,
        body: String = "本次更新说明",
        assets: String = DEFAULT_APK_ASSET,
    ): String = """{"tag_name":"$tag","body":"$body","assets":$assets}"""

    @Test
    fun reports_up_to_date_when_the_latest_tag_matches() = runBlocking {
        enqueueJson(releaseJson("v0.1.0"))

        assertThat(checker().check()).isEqualTo(UpdateChecker.Result.UpToDate)
    }

    @Test
    fun reports_an_available_release_with_its_apk_asset() = runBlocking {
        enqueueJson(
            releaseJson(
                tag = "v0.2.0",
                body = "修复一些问题\n\n新增功能",
                assets = """
                    [
                      {"name":"notes.txt","browser_download_url":"https://example.com/notes.txt","size":10},
                      {"name":"answer-assistant-0.2.0.apk",
                       "browser_download_url":"https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/answer-assistant-0.2.0.apk",
                       "size":5678,
                       "digest":"sha256:deadbeef"}
                    ]
                """.trimIndent(),
            ),
        )

        val result = checker().check()

        assertThat(result).isInstanceOf(UpdateChecker.Result.Available::class.java)
        val info = (result as UpdateChecker.Result.Available).info
        assertThat(info.versionName).isEqualTo("0.2.0")
        assertThat(info.releaseNotes).isEqualTo("修复一些问题\n\n新增功能")
        assertThat(info.apkUrl).isEqualTo(
            "https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/answer-assistant-0.2.0.apk",
        )
        assertThat(info.apkSize).isEqualTo(5678L)
        assertThat(info.sha256).isEqualTo("deadbeef")
    }

    @Test
    fun a_release_without_an_apk_asset_is_an_invalid_response() = runBlocking {
        enqueueJson(
            releaseJson(
                tag = "v0.2.0",
                assets = """[{"name":"source.zip","browser_download_url":"https://example.com/s.zip"}]""",
            ),
        )

        val result = checker().check()

        assertThat(result).isInstanceOf(UpdateChecker.Result.Failure::class.java)
        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.INVALID_RESPONSE)
    }

    @Test
    fun an_apk_asset_without_a_browser_url_is_an_invalid_response() = runBlocking {
        enqueueJson(
            releaseJson(
                tag = "v0.2.0",
                assets = """[{"name":"app.apk","size":123}]""",
            ),
        )

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.INVALID_RESPONSE)
    }

    @Test
    fun maps_a_rate_limited_403_to_rate_limit() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("x-ratelimit-remaining", "0")
                .setHeader("x-ratelimit-reset", "1700000000")
                .setBody("""{"message":"API rate limit exceeded"}"""),
        )

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.RATE_LIMIT)
    }

    @Test
    fun maps_429_to_rate_limit() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "60")
                .setBody("slow down"),
        )

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.RATE_LIMIT)
    }

    @Test
    fun maps_a_plain_server_error_to_server() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("boom"))

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.SERVER)
    }

    @Test
    fun malformed_json_is_an_invalid_response() = runBlocking {
        enqueueJson("{not-json")

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.INVALID_RESPONSE)
    }

    @Test
    fun a_missing_tag_is_an_invalid_response() = runBlocking {
        enqueueJson("""{"body":"notes","assets":$DEFAULT_APK_ASSET}""")

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.INVALID_RESPONSE)
    }

    @Test
    fun an_unparsable_remote_version_is_a_failure() = runBlocking {
        enqueueJson(releaseJson("nightly"))

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.INVALID_RESPONSE)
    }

    @Test
    fun a_network_error_is_reported_without_throwing() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = checker().check()

        assertThat((result as UpdateChecker.Result.Failure).kind)
            .isEqualTo(UpdateChecker.FailureKind.NETWORK)
    }

    @Test
    fun a_redirecting_asset_url_is_returned_verbatim_as_the_browser_url() = runBlocking {
        val redirectingAsset = server.url("/download/app.apk").toString()
        enqueueJson(
            releaseJson(
                tag = "v0.2.0",
                assets = """[{"name":"app.apk","browser_download_url":"$redirectingAsset","size":42}]""",
            ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", server.url("/cdn/app.apk").toString()),
        )

        val result = checker().check()

        val info = (result as UpdateChecker.Result.Available).info
        assertThat(info.apkUrl).isEqualTo(redirectingAsset)
        // Only the release API was requested; the checker never downloads the asset itself.
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(server.takeRequest().path).isEqualTo(RELEASES_PATH)
    }

    @Test
    fun sends_the_github_accept_header_and_app_user_agent() = runBlocking {
        enqueueJson(releaseJson("v0.1.0"))

        checker(currentVersion = "1.4.2").check()

        val request = server.takeRequest()
        assertThat(request.getHeader("Accept")).isEqualTo("application/vnd.github+json")
        assertThat(request.getHeader("User-Agent")).isEqualTo("AnswerAssistant/1.4.2")
        assertThat(request.method).isEqualTo("GET")
    }

    @Test
    fun missing_release_notes_degrade_to_an_empty_string() = runBlocking {
        enqueueJson("""{"tag_name":"v0.2.0","assets":$DEFAULT_APK_ASSET}""")

        val info = (checker().check() as UpdateChecker.Result.Available).info

        assertThat(info.releaseNotes).isEmpty()
    }

    @Test
    fun a_missing_asset_size_defaults_to_zero() = runBlocking {
        enqueueJson(
            releaseJson(
                tag = "v0.2.0",
                assets = """[{"name":"app.apk","browser_download_url":"https://github.com/a/b/app.apk"}]""",
            ),
        )

        val info = (checker().check() as UpdateChecker.Result.Available).info

        assertThat(info.apkSize).isEqualTo(0L)
        assertThat(info.sha256).isNull()
    }

    private companion object {
        const val RELEASES_PATH = "/repos/JacobHu0723/answer-assistant/releases/latest"
        const val DEFAULT_APK_ASSET =
            """[{"name":"app.apk","browser_download_url":"https://github.com/a/b/releases/download/v0.2.0/app.apk","size":1234,"digest":"sha256:abc"}]"""
    }
}
