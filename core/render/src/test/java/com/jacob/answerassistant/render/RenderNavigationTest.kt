package com.jacob.answerassistant.render

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Exact navigation allow-list for the offline renderer (M1). */
class RenderNavigationTest {

    @Test
    fun allows_the_bundled_page_and_its_fragment_form() {
        assertThat(isAllowedRenderNavigation("file:///android_asset/render/index.html")).isTrue()
        assertThat(isAllowedRenderNavigation("file:///android_asset/render/index.html#math"))
            .isTrue()
    }

    @Test
    fun rejects_traversal_and_suffix_tricks() {
        assertThat(isAllowedRenderNavigation("file:///android_asset/render/../secret.html"))
            .isFalse()
        assertThat(isAllowedRenderNavigation("file:///android_asset/render/index.html.evil"))
            .isFalse()
        assertThat(isAllowedRenderNavigation("file:///android_asset/render/%2e%2e/secret.html"))
            .isFalse()
    }

    @Test
    fun rejects_other_schemes_and_hosts() {
        assertThat(isAllowedRenderNavigation("https://example.com/render/index.html")).isFalse()
        assertThat(isAllowedRenderNavigation("content://com.example/render/index.html")).isFalse()
        assertThat(isAllowedRenderNavigation("file:///data/data/app/render/index.html")).isFalse()
    }
}
