package com.jacob.answerassistant.ui.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The screen re-masks any hint it is handed: a caller bug must not render a full API key.
 * A valid hint is already the mask prefix plus at most the last four characters.
 */
class MaskedHintTest {

    @Test
    fun a_valid_masked_hint_is_shown_unchanged() {
        assertThat(maskedKeyHint("••••1234")).isEqualTo("••••1234")
    }

    @Test
    fun a_full_key_handed_to_the_screen_is_masked_again() {
        assertThat(maskedKeyHint("sk-secret-value")).isEqualTo("••••alue")
    }

    @Test
    fun a_fixed_mask_keeps_its_form() {
        assertThat(maskedKeyHint("••••")).isEqualTo("••••")
    }
}
