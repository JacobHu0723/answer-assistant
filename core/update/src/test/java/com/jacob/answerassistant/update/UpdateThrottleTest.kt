package com.jacob.answerassistant.update

import com.google.common.truth.Truth.assertThat
import java.util.concurrent.TimeUnit
import org.junit.Test

class UpdateThrottleTest {

    private val interval = TimeUnit.HOURS.toMillis(24)

    @Test
    fun a_missing_timestamp_always_checks() {
        assertThat(UpdateThrottle.shouldCheck(lastCheckAt = null, now = 0L)).isTrue()
    }

    @Test
    fun checks_again_after_the_interval_has_elapsed() {
        assertThat(UpdateThrottle.shouldCheck(0L, interval)).isTrue()
        assertThat(UpdateThrottle.shouldCheck(0L, interval + 1)).isTrue()
    }

    @Test
    fun stays_quiet_just_before_the_interval_ends() {
        assertThat(UpdateThrottle.shouldCheck(0L, interval - 1)).isFalse()
    }

    @Test
    fun honors_a_custom_interval() {
        assertThat(UpdateThrottle.shouldCheck(lastCheckAt = 1_000L, now = 1_500L, interval = 500L))
            .isTrue()
        assertThat(UpdateThrottle.shouldCheck(lastCheckAt = 1_000L, now = 1_499L, interval = 500L))
            .isFalse()
    }

    @Test
    fun a_backwards_clock_triggers_a_check_instead_of_blocking() {
        assertThat(UpdateThrottle.shouldCheck(lastCheckAt = 10_000L, now = 5_000L)).isTrue()
    }

    @Test
    fun default_interval_is_one_day() {
        assertThat(UpdateThrottle.DEFAULT_INTERVAL_MS).isEqualTo(TimeUnit.HOURS.toMillis(24))
    }
}
