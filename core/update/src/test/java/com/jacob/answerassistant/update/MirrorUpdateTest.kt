package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Test

class MirrorUpdateTest {
    private val checksum = "a".repeat(64)

    private fun release(version: String, mirror: Boolean, preview: Boolean = false): String {
        val url = if (mirror) UpdateChecker.giteeApkUrl(version) else UpdateChecker.fallbackApkUrl(version)
        val props = if (mirror) "" else ""","size":3456,"digest":"sha256:$checksum""""
        return """{"tag_name":"v$version","prerelease":$preview,"body":"更新说明\n\nSHA-256: $checksum",
            "assets":[{"name":"source.zip"},{"name":"answer-assistant-$version.apk",
            "browser_download_url":"$url"$props}]}"""
    }

    private fun check(gh: MockResponse, mirror: MockResponse): UpdateChecker.Result {
        MockWebServer().use { first ->
            MockWebServer().use { second ->
                first.enqueue(gh)
                first.enqueue(MockResponse().setResponseCode(500))
                second.enqueue(mirror)
                val checker = UpdateChecker(
                    currentVersion = "0.1.3", releasesUrl = first.url("/releases").toString(),
                    feedUrl = first.url("/atom").toString(), mirrorUrl = second.url("/gitee").toString(),
                )
                return runBlocking { checker.check() }
            }
        }
    }

    @Test
    fun faster_gitee_source_is_preferred_and_enriched_with_the_primary_digest() {
        val result = check(
            MockResponse().setBody(release("0.2.0", false)).setBodyDelay(260, TimeUnit.MILLISECONDS),
            MockResponse().setBody(release("0.2.0", true)),
        ) as UpdateChecker.Result.Available
        assertThat(result.info.apkUrl).isEqualTo(UpdateChecker.giteeApkUrl("0.2.0"))
        assertThat(result.info.alternateApkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
        assertThat(result.info.apkSize).isEqualTo(3456L)
        assertThat(result.info.sha256).isEqualTo(checksum)
        assertThat(result.info.releaseNotes).isEqualTo("更新说明")
    }

    @Test
    fun github_offline_still_gets_a_verified_update_from_gitee() {
        val result = check(MockResponse().setResponseCode(403), MockResponse().setBody(release("0.2.0", true)))
            as UpdateChecker.Result.Available
        assertThat(result.info.sha256).isEqualTo(checksum)
        assertThat(result.info.apkSize).isEqualTo(0)
        assertThat(result.info.apkUrl).isEqualTo("https://gitee.com/jacobhu0723/answer-assistant/releases/download/v0.2.0/answer-assistant-0.2.0.apk")
        assertThat(result.info.alternateApkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
    }

    @Test
    fun github_is_selected_when_it_responds_first_with_the_same_stable_release() {
        val result = check(
            MockResponse().setBody(release("0.2.0", false)),
            MockResponse().setBody(release("0.2.0", true)).setBodyDelay(250, TimeUnit.MILLISECONDS),
        ) as UpdateChecker.Result.Available
        assertThat(result.info.apkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
        assertThat(result.info.alternateApkUrl).isEqualTo(UpdateChecker.giteeApkUrl("0.2.0"))
    }

    @Test
    fun gitee_can_report_a_newer_release_even_if_github_is_still_syncing() {
        val result = check(
            MockResponse().setBody(release("0.1.3", false)),
            MockResponse().setBody(release("0.2.0", true)).setBodyDelay(120, TimeUnit.MILLISECONDS),
        ) as UpdateChecker.Result.Available
        assertThat(result.info.versionName).isEqualTo("0.2.0")
        assertThat(result.info.apkUrl).isEqualTo(UpdateChecker.giteeApkUrl("0.2.0"))
        assertThat(result.info.alternateApkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
    }

    @Test
    fun conflicting_digest_disables_the_mirror_including_for_fallback() {
        val result = check(
            MockResponse().setBody(release("0.2.0", false)).setBodyDelay(150, TimeUnit.MILLISECONDS),
            MockResponse().setBody(release("0.2.0", true).replace(checksum, "f".repeat(64))),
        ) as UpdateChecker.Result.Available
        assertThat(result.info.apkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
        assertThat(result.info.alternateApkUrl).isNull()
    }

    @Test
    fun invalid_mirror_cannot_produce_an_available_result_on_its_own() {
        val valid = release("0.2.0", true)
        for (body in listOf(
            valid.replace(checksum, ""),
            valid.replace("/jacobhu0723/", "/another/"),
            valid.replace("v0.2.0", "v0.2.0-beta"),
            valid.replace("prerelease", "draft").replace("false", "true"),
        )) {
            val result = check(MockResponse().setResponseCode(503), MockResponse().setBody(body))
            assertThat(result).isInstanceOf(UpdateChecker.Result.Failure::class.java)
        }
    }

    @Test
    fun a_lagging_mirror_cannot_hide_a_new_release_or_downgrade_the_fallback() {
        for (older in listOf("0.1.3", "0.1.9")) {
            val result = check(
                MockResponse().setBody(release("0.2.0", false)).setBodyDelay(160, TimeUnit.MILLISECONDS),
                MockResponse().setBody(release(older, true)),
            ) as UpdateChecker.Result.Available
            assertThat(result.info.versionName).isEqualTo("0.2.0")
            assertThat(result.info.apkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
            assertThat(result.info.alternateApkUrl).isEqualTo(UpdateChecker.giteeApkUrl("0.2.0"))
        }
    }

    @Test
    fun reject_preview_or_untrusted_mirror_asset_urls_and_mismatched_checksums() {
        val valid = release("0.2.0", true)
        for (body in listOf(
            release("0.3.0", true, preview = true),
            valid.replace("/jacobhu0723/", "/other-account/"),
            valid.replace(checksum, "bad"),
            valid.replace("https://gitee.com/", "http://gitee.com/"),
        )) {
            val result = check(MockResponse().setBody(release("0.2.0", false)), MockResponse().setBody(body))
                as UpdateChecker.Result.Available
            assertThat(result.info.apkUrl).isEqualTo(UpdateChecker.fallbackApkUrl("0.2.0"))
            assertThat(result.info.sha256).isEqualTo(checksum)
        }
    }
}
