package com.yanglinkui.bochoy.grinder.session

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Test

class ResultCheckScheduleTest {
    @Test
    fun connectedChecksRetryEveryThreeHundredMillisecondsBeforeThirdFailure() {
        val schedule = ResultCheckSchedule()

        assertEquals(
            ResultCheckSchedule.NextCheck.Retry(300.milliseconds),
            schedule.recordFailedCheck(requiresReconnect = false),
        )
        assertEquals(
            ResultCheckSchedule.NextCheck.Retry(300.milliseconds),
            schedule.recordFailedCheck(requiresReconnect = false),
        )
        assertEquals(
            ResultCheckSchedule.NextCheck.Failed,
            schedule.recordFailedCheck(requiresReconnect = false),
        )
    }

    @Test
    fun reconnectChecksUseOneAndTwoSecondsBeforeThirdFailure() {
        val schedule = ResultCheckSchedule()

        assertEquals(
            ResultCheckSchedule.NextCheck.Retry(1.seconds),
            schedule.recordFailedCheck(requiresReconnect = true),
        )
        assertEquals(
            ResultCheckSchedule.NextCheck.Retry(2.seconds),
            schedule.recordFailedCheck(requiresReconnect = true),
        )
        assertEquals(
            ResultCheckSchedule.NextCheck.Failed,
            schedule.recordFailedCheck(requiresReconnect = true),
        )
    }

    @Test
    fun validResultResetsConsecutiveFailureCount() {
        val schedule = ResultCheckSchedule()
        schedule.recordFailedCheck(requiresReconnect = false)
        schedule.recordFailedCheck(requiresReconnect = false)

        schedule.recordSuccessfulCheck()

        assertEquals(0, schedule.consecutiveFailures)
        assertEquals(
            ResultCheckSchedule.NextCheck.Retry(300.milliseconds),
            schedule.recordFailedCheck(requiresReconnect = false),
        )
    }
}
