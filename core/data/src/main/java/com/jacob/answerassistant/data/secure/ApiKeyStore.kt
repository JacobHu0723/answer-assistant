package com.jacob.answerassistant.data.secure

/** Never fall back to the legacy "custom" key: it has no recorded destination. */
fun apiKeyId(providerId: String, baseUrl: String): String =
    if (providerId == "custom") "custom:${baseUrl.trim().trimEnd('/')}" else providerId

/**
 * Read access to the per-provider API keys.
 *
 * Consumers (such as the session layer) depend on this narrow interface so they can
 * be tested without the Android Keystore; [SecureKeyStore] is the production
 * implementation.
 */
interface ApiKeyStore {

    /** Returns the decrypted key for [providerId], or null when none is configured. */
    fun getKey(providerId: String): String?

    /** Encrypts and stores [key] for [providerId], replacing any existing value. */
    fun putKey(providerId: String, key: String)

    /** Removes the stored key for [providerId], if any. */
    fun removeKey(providerId: String)

    /** Removes every stored key. */
    fun clear()
}
