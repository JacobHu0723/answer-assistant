package com.jacob.answerassistant.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.onboarding.SharedPreferencesDragHintSeenStore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The 按住顶部拖动 hint is a once-per-installation affordance: it must survive capture stop,
 * process death and app restart, so the latch cannot live in memory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DragHintSeenStoreTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun a_fresh_install_has_not_seen_the_hint() {
        val store = SharedPreferencesDragHintSeenStore(context)

        assertThat(store.hasSeenDragHint()).isFalse()
    }

    @Test
    fun marking_the_hint_seen_is_remembered_by_the_next_instance() {
        SharedPreferencesDragHintSeenStore(context).markDragHintSeen()

        val reopened = SharedPreferencesDragHintSeenStore(context)

        assertThat(reopened.hasSeenDragHint()).isTrue()
    }

    @Test
    fun marking_twice_stays_seen() {
        val store = SharedPreferencesDragHintSeenStore(context)

        store.markDragHintSeen()
        store.markDragHintSeen()

        assertThat(store.hasSeenDragHint()).isTrue()
    }
}
