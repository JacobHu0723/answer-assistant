package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateInstallerTest {
    private val version = "0.2.0"
    private val github = UpdateChecker.fallbackApkUrl(version)
    private val gitee = UpdateChecker.giteeApkUrl(version)

    @Test
    fun allows_https_github_release_paths() {
        assertThat(isAllowedUpdateUrl(github)).isTrue()
        assertThat(isAllowedUpdateUrl(gitee)).isTrue()
    }

    @Test
    fun treats_the_scheme_and_host_case_insensitively() {
        assertThat(isAllowedUpdateUrl(github.replace("https://github", "HTTPS://GitHub"))).isTrue()
    }

    @Test
    fun rejects_untrusted_release_locations_and_version_substitution() {
        for (url in listOf(
            github.replace("JacobHu0723", "fake"), gitee.replace("jacobhu0723", "fake"),
            github.replace("github.com", "token@github.com"), gitee.replace("gitee.com", "gitee.com:9000"),
            gitee.replace("/v0.2.0/", "/v0.1.2/"), gitee.replace("https://", "http://"),
            gitee + "?next=login", github.replace("/download/", "/download/../"),
        )) assertThat(isAllowedUpdateUrl(url)).isFalse()
    }

    @Test
    fun fallback_restarts_the_file_on_network_html_checksum_or_signer_failure() = runBlocking {
        val data = "signed-apk".toByteArray()
        val checksum = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        for (failure in listOf("offline", "html", "truncated", "checksum", "signer", "none")) {
            val requests = mutableListOf<String>()
            val progress = mutableListOf<Int>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.toString()
                requests.add(url)
                val bytes = if (url == github) data else when (failure) {
                    "offline" -> throw IOException()
                    "html" -> "<html>login</html>".toByteArray()
                    "truncated" -> data.copyOf(4)
                    "checksum" -> ByteArray(data.size)
                    else -> data
                }
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body(bytes.toResponseBody()).build()
            }.build()
            val output = ByteArrayOutputStream()
            val info = UpdateInfo(version, "", gitee, data.size.toLong(), checksum, github)
            downloadRelease(client, info, { output.apply { reset() } }, {
                requests.last() == github || failure != "signer"
            }, progress::add)
            val expected = if (failure == "none") listOf(gitee) else listOf(gitee, github)
            assertThat(requests).containsExactlyElementsIn(expected).inOrder()
            assertThat(progress.count { it == 100 }).isEqualTo(1)
            assertThat(progress.last()).isEqualTo(100)
            assertThat(output.toByteArray()).isEqualTo(data)
        }
    }

    @Test
    fun never_tries_a_different_version_or_host_after_network_failure() {
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests.add(chain.request().url.toString())
            throw IOException()
        }.build()
        for (fallback in listOf(UpdateChecker.giteeApkUrl("0.1.3"), "https://example.org/file.apk")) {
            requests.clear()
            val info = UpdateInfo(version, "", github, 0, null, fallback)
            assertThrows(IOException::class.java) {
                runBlocking { downloadRelease(client, info, { ByteArrayOutputStream() }, { true }) {} }
            }
            assertThat(requests).containsExactly(github)
        }
    }

    @Test
    fun no_installable_result_if_both_apks_are_invalid() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("unsigned".toResponseBody()).build()
        }.build()
        val info = UpdateInfo(version, "", gitee, 0, null, github)
        assertThrows(InvalidUpdatePackage::class.java) {
            runBlocking {
                downloadRelease(client, info, { ByteArrayOutputStream() }, { false }) {
                    assertThat(it).isLessThan(100)
                }
            }
        }
    }

    @Test
    fun rejects_cleartext_urls() {
        assertThat(isAllowedUpdateUrl("http://github.com/JacobHu0723/a.apk")).isFalse()
    }

    @Test
    fun rejects_lookalike_and_redirect_target_hosts() {
        assertThat(isAllowedUpdateUrl("https://github.com.evil.com/a.apk")).isFalse()
        assertThat(isAllowedUpdateUrl("https://objects.githubusercontent.com/a.apk")).isFalse()
        assertThat(isAllowedUpdateUrl("https://evil.com/github.com/a.apk")).isFalse()
    }

    @Test
    fun rejects_non_https_schemes() {
        assertThat(isAllowedUpdateUrl("ftp://github.com/a.apk")).isFalse()
    }

    @Test
    fun rejects_the_bare_github_root() {
        assertThat(isAllowedUpdateUrl("https://github.com")).isFalse()
        assertThat(isAllowedUpdateUrl("https://github.com/")).isFalse()
    }

    @Test
    fun rejects_malformed_urls() {
        assertThat(isAllowedUpdateUrl("not a url")).isFalse()
        assertThat(isAllowedUpdateUrl("")).isFalse()
    }
}
