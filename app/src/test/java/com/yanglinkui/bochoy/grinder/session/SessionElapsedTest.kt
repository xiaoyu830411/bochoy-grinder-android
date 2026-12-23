package com.yanglinkui.bochoy.grinder.session

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionElapsedTest {
    @Test
    fun countsWholeSecondsFromRealStart() {
        val start = Instant.parse("2026-01-01T00:00:00Z")
        assertEquals(0, SessionElapsed.seconds(start, start))
        assertEquals(4, SessionElapsed.seconds(start, start.plusMillis(4_999)))
        assertEquals(5, SessionElapsed.seconds(start, start.plusMillis(5_000)))
    }

    @Test
    fun neverReturnsNegativeTime() {
        val start = Instant.parse("2026-01-01T00:00:10Z")
        assertEquals(0, SessionElapsed.seconds(start, start.minusSeconds(20)))
    }
}
