package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Pure existence check behind the detail screen's original-image row (M6). */
class OriginalImageTest {

    @Test
    fun blank_path_has_no_original_image() {
        assertThat(originalImageExists("") { true }).isFalse()
        assertThat(originalImageExists("   ") { true }).isFalse()
    }

    @Test
    fun an_existing_file_is_present() {
        assertThat(originalImageExists("history/a.webp") { it == "history/a.webp" }).isTrue()
    }

    @Test
    fun a_deleted_file_is_missing() {
        assertThat(originalImageExists("history/a.webp") { false }).isFalse()
    }
}
