package com.jacob.answerassistant.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.secure.SecureKeyStore
import java.io.File
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecureKeyStoreTest {

    private lateinit var context: Context
    private lateinit var store: SecureKeyStore

    private val prefsFile: File
        get() = File(context.applicationInfo.dataDir, "shared_prefs/$PREFS_NAME.xml")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clearPreferences()
        store = SecureKeyStore(context)
    }

    @After
    fun tearDown() {
        store.clear()
    }

    @Test
    fun key_round_trips_and_is_not_stored_in_plaintext() {
        store.putKey("deepseek", "sk-test-123")

        assertThat(store.getKey("deepseek")).isEqualTo("sk-test-123")
        assertThat(prefsFile.exists()).isTrue()
        assertThat(prefsFile.readText()).doesNotContain("sk-test-123")
    }

    @Test
    fun getKey_returnsNullForUnknownProvider() {
        assertThat(store.getKey("unknown")).isNull()
    }

    @Test
    fun putKey_usesFreshIvForEveryWrite() {
        store.putKey("deepseek", "sk-same")
        val first = rawStoredValue("deepseek")
        store.putKey("deepseek", "sk-same")
        val second = rawStoredValue("deepseek")

        assertThat(first).isNotNull()
        assertThat(second).isNotNull()
        assertThat(second).isNotEqualTo(first)
        assertThat(store.getKey("deepseek")).isEqualTo("sk-same")
    }

    @Test
    fun removeKey_removesOnlyRequestedEntry() {
        store.putKey("deepseek", "sk-deepseek")
        store.putKey("zhipu", "sk-zhipu")

        store.removeKey("deepseek")

        assertThat(store.getKey("deepseek")).isNull()
        assertThat(store.getKey("zhipu")).isEqualTo("sk-zhipu")
    }

    @Test
    fun clear_removesAllEntries() {
        store.putKey("deepseek", "sk-deepseek")
        store.putKey("zhipu", "sk-zhipu")

        store.clear()

        assertThat(store.getKey("deepseek")).isNull()
        assertThat(store.getKey("zhipu")).isNull()
        assertThat(rawStoredValue("deepseek")).isNull()
    }

    @Test
    fun getKey_returnsNullForCorruptedCiphertext() {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("deepseek", CORRUPTED_PAYLOAD)
            .commit()

        assertThat(store.getKey("deepseek")).isNull()
    }

    private fun rawStoredValue(providerId: String): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(providerId, null)

    private fun clearPreferences() {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        prefsFile.delete()
    }

    private companion object {
        const val PREFS_NAME = "secure_keys"

        /** Base64 of 32 arbitrary bytes: long enough to pass the IV split, invalid as a GCM payload. */
        const val CORRUPTED_PAYLOAD = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    }
}
