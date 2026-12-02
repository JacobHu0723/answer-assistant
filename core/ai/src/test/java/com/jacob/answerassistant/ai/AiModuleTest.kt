package com.jacob.answerassistant.ai

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.ai.di.AiModule
import org.junit.Test

/** Production HTTP client policy: no redirect replay, no silent connection retry (M3). */
class AiModuleTest {

    @Test
    fun client_does_not_follow_redirects_or_retry_failed_connections() {
        val client = AiModule.createHttpClient()

        assertThat(client.followRedirects).isFalse()
        assertThat(client.retryOnConnectionFailure).isFalse()
    }
}
