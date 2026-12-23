package com.yanglinkui.bochoy.grinder.session

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Counts complete result checks, not connection successes or write responses (ADR 0019). */
internal class ResultCheckSchedule {
    sealed interface NextCheck {
        data class Retry(val delay: Duration) : NextCheck
        data object Failed : NextCheck
    }

    var consecutiveFailures = 0
        private set

    fun recordSuccessfulCheck() {
        consecutiveFailures = 0
    }

    fun recordFailedCheck(requiresReconnect: Boolean): NextCheck {
        consecutiveFailures++
        if (consecutiveFailures >= 3) return NextCheck.Failed
        return NextCheck.Retry(
            if (requiresReconnect) consecutiveFailures.seconds else 300.milliseconds,
        )
    }
}
