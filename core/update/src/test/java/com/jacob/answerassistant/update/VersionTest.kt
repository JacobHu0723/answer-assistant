package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VersionTest {

    @Test
    fun parses_plain_semantic_versions() {
        assertThat(parseVersion("0.1.0")).isEqualTo(SemanticVersion(0, 1, 0))
        assertThat(parseVersion("12.34.56")).isEqualTo(SemanticVersion(12, 34, 56))
    }

    @Test
    fun strips_a_leading_v_and_whitespace() {
        assertThat(parseVersion(" v0.2.0 ")).isEqualTo(SemanticVersion(0, 2, 0))
    }

    @Test
    fun treats_a_missing_patch_as_zero() {
        assertThat(parseVersion("0.1")).isEqualTo(SemanticVersion(0, 1, 0))
        assertThat(parseVersion("2")).isEqualTo(SemanticVersion(2, 0, 0))
    }

    @Test
    fun ignores_pre_release_and_build_suffixes() {
        assertThat(parseVersion("1.2.3-beta.4")).isEqualTo(SemanticVersion(1, 2, 3))
        assertThat(parseVersion("v1.2.3+build.5")).isEqualTo(SemanticVersion(1, 2, 3))
    }

    @Test
    fun rejects_non_numeric_or_overlong_versions() {
        assertThat(parseVersion("nightly")).isNull()
        assertThat(parseVersion("1.x.0")).isNull()
        assertThat(parseVersion("1.2.3.4")).isNull()
        assertThat(parseVersion("")).isNull()
        assertThat(parseVersion("v")).isNull()
        assertThat(parseVersion("1..3")).isNull()
    }

    @Test
    fun compares_numerically_without_string_ordering() {
        assertThat(compareVersions("0.1.10", "0.1.9")).isGreaterThan(0)
        assertThat(compareVersions("0.1.9", "0.1.10")).isLessThan(0)
    }

    @Test
    fun equal_versions_compare_as_zero_across_tag_spellings() {
        assertThat(compareVersions("0.1", "0.1.0")).isEqualTo(0)
        assertThat(compareVersions("v0.1.0", "0.1.0")).isEqualTo(0)
        assertThat(compareVersions("0.1.0-beta.1", "0.1.0")).isEqualTo(0)
    }

    @Test
    fun newer_remote_compares_positive() {
        assertThat(compareVersions("v0.2.0", "0.1.0")).isGreaterThan(0)
        assertThat(compareVersions("1.0", "0.9.9")).isGreaterThan(0)
    }

    @Test
    fun unparsable_remote_returns_null() {
        assertThat(compareVersions("nightly", "0.1.0")).isNull()
    }
}
