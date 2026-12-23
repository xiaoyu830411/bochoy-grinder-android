package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import java.time.Instant
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTrackerTest {

    private class Fixture(val scope: TestScope) {
        val fake = FakeGattTransport()
        var now: Instant = Instant.ofEpochSecond(1000)
        val log = DiagnosticLog()
        val tracker = SessionTracker(
            transport = fake,
            now = { now },
            diagnostics = log,
            scope = scope.backgroundScope,
        )
        val events = mutableListOf<SessionEvent>()
        val states = mutableListOf<GrinderSystemState>()

        suspend fun start() {
            tracker.start()
            scope.backgroundScope.launch(UnconfinedTestDispatcher(scope.testScheduler)) {
                tracker.events.collect { events.add(it) }
            }
            scope.backgroundScope.launch(UnconfinedTestDispatcher(scope.testScheduler)) {
                tracker.systemStates.collect { states.add(it) }
            }
        }
    }

    @Test
    fun `app initiated session starts only on real grinding and completes on real idle`() = runTest {
        val f = Fixture(this)
        f.start()

        // Write response / intent alone never proves start.
        f.tracker.markAppInitiatedStart()
        runCurrent()
        assertTrue(f.events.isEmpty())

        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(listOf(SessionEvent.SessionStarted(SessionOrigin.APP_INITIATED, Instant.ofEpochSecond(1000))), f.events)

        // Duplicate grinding notification must not emit another start.
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(1, f.events.size)

        f.now = Instant.ofEpochSecond(2000)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertEquals(
            SessionEvent.SessionCompleted(
                SessionSummary(SessionOrigin.APP_INITIATED, manuallyStopped = false, Instant.ofEpochSecond(1000), Instant.ofEpochSecond(2000))
            ),
            f.events.last(),
        )
    }

    @Test
    fun `write response alone never completes session without real idle`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        advanceUntilIdle()
        assertEquals(1, f.events.size)
        assertTrue(f.tracker.snapshot.value.activeOrigin == SessionOrigin.APP_INITIATED)
    }

    @Test
    fun `cancelled app start classifies next physical run as physical`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.tracker.cancelAppInitiatedStart()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(SessionOrigin.PHYSICAL_BUTTON, (f.events.single() as SessionEvent.SessionStarted).origin)
    }

    @Test
    fun `physical button session has physical origin and never claims app origin`() = runTest {
        val f = Fixture(this)
        f.start()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        f.now = Instant.ofEpochSecond(3000)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertEquals(
            listOf(
                SessionEvent.SessionStarted(SessionOrigin.PHYSICAL_BUTTON, Instant.ofEpochSecond(1000)),
                SessionEvent.SessionCompleted(
                    SessionSummary(SessionOrigin.PHYSICAL_BUTTON, false, Instant.ofEpochSecond(1000), Instant.ofEpochSecond(3000))
                ),
            ),
            f.events,
        )
    }

    @Test
    fun `parameter adjustment emits adjustment events instead of grind session and clears context`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markParameterAdjustment()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        f.now = Instant.ofEpochSecond(2000)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        f.now = Instant.ofEpochSecond(3000)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        f.now = Instant.ofEpochSecond(4000)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()

        assertEquals(
            listOf(
                SessionEvent.ParameterAdjustmentStarted(Instant.ofEpochSecond(1000)),
                SessionEvent.ParameterAdjustmentCompleted(Instant.ofEpochSecond(2000)),
                SessionEvent.SessionStarted(SessionOrigin.PHYSICAL_BUTTON, Instant.ofEpochSecond(3000)),
                SessionEvent.SessionCompleted(
                    SessionSummary(SessionOrigin.PHYSICAL_BUTTON, false, Instant.ofEpochSecond(3000), Instant.ofEpochSecond(4000))
                ),
            ),
            f.events,
        )
    }

    @Test
    fun `active read idle completes adjustment and active read grinding starts adjustment if notification was lost`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markParameterAdjustment()

        f.tracker.handleActiveSystemStateRead(GrinderSystemState.Grinding)
        assertEquals(listOf(SessionEvent.ParameterAdjustmentStarted(Instant.ofEpochSecond(1000))), f.events)

        assertTrue(f.tracker.completeParameterAdjustmentFromActiveRead())
        assertFalse(f.tracker.completeParameterAdjustmentFromActiveRead())
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(SessionOrigin.PHYSICAL_BUTTON, (f.events[2] as SessionEvent.SessionStarted).origin)
    }

    @Test
    fun `cancel adjustment suppresses already-running state until real idle`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markParameterAdjustment()
        assertTrue(f.tracker.cancelParameterAdjustment())
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(listOf(SessionEvent.SessionStarted(SessionOrigin.PHYSICAL_BUTTON, Instant.ofEpochSecond(1000))), f.events)

        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        f.tracker.markParameterAdjustment()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertTrue(f.tracker.cancelParameterAdjustment())
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(3, f.events.size)
        assertTrue(f.tracker.snapshot.value.suppressRunningUntilIdle)

        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(4, f.events.size)
        assertEquals(SessionOrigin.PHYSICAL_BUTTON, (f.events[3] as SessionEvent.SessionStarted).origin)
        assertFalse(f.tracker.snapshot.value.isParameterAdjustmentInProgress)
    }

    @Test
    fun `manual stop flag is carried into session summary`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        f.tracker.markManualStopRequested()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        val summary = (f.events.last() as SessionEvent.SessionCompleted).summary
        assertTrue(summary.manuallyStopped)
        assertEquals(SessionOrigin.APP_INITIATED, summary.origin)
    }

    @Test
    fun `snapshot restore preserves app session start and manual stop but not stale state`() = runTest {
        val original = Fixture(this)
        original.start()
        original.tracker.markAppInitiatedStart()
        original.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        original.tracker.markManualStopRequested()
        runCurrent()
        val captured = original.tracker.captureSnapshot()

        val restored = Fixture(this)
        restored.now = Instant.ofEpochSecond(3000)
        restored.tracker.restoreSnapshot(captured)
        assertEquals(null, restored.tracker.snapshot.value.latestState)
        assertEquals(Instant.ofEpochSecond(1000), restored.tracker.snapshot.value.sessionStartedAt)
        assertEquals(SessionOrigin.APP_INITIATED, restored.tracker.snapshot.value.activeOrigin)
        assertTrue(restored.tracker.snapshot.value.isManualStopRequested)
        restored.start()
        restored.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()

        val summary = (restored.events.single() as SessionEvent.SessionCompleted).summary
        assertEquals(Instant.ofEpochSecond(1000), summary.startedAt)
        assertEquals(Instant.ofEpochSecond(3000), summary.endedAt)
        assertTrue(summary.manuallyStopped)
    }

    @Test
    fun `fresh idle clears pending start and suppression without inventing a record`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.tracker.handleActiveSystemStateRead(GrinderSystemState.Idle)
        assertFalse(f.tracker.snapshot.value.isAppStartPending)
        assertTrue(f.events.isEmpty())

        f.tracker.markParameterAdjustment()
        f.tracker.handleActiveSystemStateRead(GrinderSystemState.Grinding)
        assertTrue(f.tracker.cancelParameterAdjustment())
        val restored = Fixture(this)
        restored.tracker.restoreSnapshot(f.tracker.captureSnapshot())
        restored.start()
        restored.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertTrue(restored.events.isEmpty())
        restored.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        restored.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertEquals(SessionOrigin.PHYSICAL_BUTTON, (restored.events.single() as SessionEvent.SessionStarted).origin)
    }

    @Test
    fun `unknown raw state is published without ending active session or adjustment`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 2)
        runCurrent()
        assertEquals(1, f.events.size)
        assertEquals(listOf(GrinderSystemState.Grinding, GrinderSystemState.Unknown(2)), f.states)
        assertEquals(GrinderSystemState.Unknown(2), f.tracker.snapshot.value.latestState)

        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertEquals(2, f.events.size)
    }

    @Test
    fun `wrong length notification is dropped logged and never treated as idle`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        f.fake.simulateRawNotification(Characteristic.SYSTEM_STATE, byteArrayOf(0x00))
        runCurrent()

        assertEquals(1, f.events.size)
        assertEquals(listOf(GrinderSystemState.Grinding), f.states)
        val warnings = f.log.entries().filter { it.category == "SYS_STATE" }
        assertEquals(1, warnings.size)
        assertEquals(DiagnosticLog.Level.WARNING, warnings.first().level)
    }

    @Test
    fun `non state notifications are logged with uuid and bytes but produce no events`() = runTest {
        val f = Fixture(this)
        f.start()
        f.fake.simulateNotification(Characteristic.SERVO_ANGLE, 830)
        runCurrent()
        assertTrue(f.events.isEmpty())
        assertTrue(f.states.isEmpty())
        val entry = f.log.entries().first { it.category == "GATT_NOTIFICATION" }
        assertTrue(entry.message.contains(Characteristic.SERVO_ANGLE.uuid))
        assertTrue(entry.message.contains("bytes=03 3E"))
    }

    @Test
    fun `idle without active session emits no event`() = runTest {
        val f = Fixture(this)
        f.start()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertTrue(f.events.isEmpty())
        assertEquals(listOf(GrinderSystemState.Idle), f.states)
    }

    @Test
    fun `transport disconnect finishes tracker flows without inventing session completion`() = runTest {
        val f = Fixture(this)
        f.start()
        f.tracker.markAppInitiatedStart()
        f.fake.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        f.fake.disconnect()
        runCurrent()
        assertEquals(1, f.events.size)
        assertTrue(f.tracker.snapshot.value.isClosed)
    }
}
