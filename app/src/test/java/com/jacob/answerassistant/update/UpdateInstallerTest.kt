package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UpdateInstallerTest {

    @Test
    fun allows_https_github_release_paths() {
        assertThat(
            isAllowedUpdateUrl(
                "https://github.com/JacobHu0723/answer-assistant/releases/download/v0.2.0/app.apk",
            ),
        ).isTrue()
    }

    @Test
    fun treats_the_scheme_and_host_case_insensitively() {
        assertThat(isAllowedUpdateUrl("HTTPS://GitHub.com/JacobHu0723/a.apk")).isTrue()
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
