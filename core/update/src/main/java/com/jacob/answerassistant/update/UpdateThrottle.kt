package com.jacob.answerassistant.update

import java.util.concurrent.TimeUnit

/** Decides whether the startup update check is due. */
object UpdateThrottle {

    val DEFAULT_INTERVAL_MS: Long = TimeUnit.HOURS.toMillis(24)

    /**
     * True when no check was recorded yet, when the interval has elapsed, or when the clock
     * moved backwards (a re-check is safer than blocking for an arbitrary time).
     */
    fun shouldCheck(
        lastCheckAt: Long?,
        now: Long,
        interval: Long = DEFAULT_INTERVAL_MS,
    ): Boolean {
        if (lastCheckAt == null) return true
        if (now < lastCheckAt) return true
        return now - lastCheckAt >= interval
    }
}
