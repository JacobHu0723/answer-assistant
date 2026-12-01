package com.jacob.answerassistant.ai

import com.jacob.answerassistant.ai.di.AiModule
import org.junit.Assert.assertEquals
import org.junit.Test

class AiModuleTest {

    @Test
    fun streaming_client_uses_long_timeouts() {
        val client = AiModule.createHttpClient()

        assertEquals(15_000, client.connectTimeoutMillis)
        assertEquals(120_000, client.readTimeoutMillis)
        assertEquals(30_000, client.writeTimeoutMillis)
        assertEquals(0, client.callTimeoutMillis)
    }
}
