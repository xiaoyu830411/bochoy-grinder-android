package com.yanglinkui.bochoy.grinder.session

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.BootCommand
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import com.yanglinkui.bochoy.grinder.core.ble.FakeGattTransport
import com.yanglinkui.bochoy.grinder.core.ble.GrindParameters
import com.yanglinkui.bochoy.grinder.core.ble.TransportException
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GrindSessionCoordinatorTest {
    @Test
    fun writeResponseDoesNotStartTimerAndRealIdleCreatesRecord() = runTest {
        val fixture = fixture()
        fixture.transport.installNormalReactions()
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)

        fixture.coordinator.start()
        runCurrent()
        assertEquals(GrindSessionCoordinator.Phase.Starting, fixture.coordinator.state.value.phase)
        assertTrue(fixture.records.isEmpty())

        clock = clock.plusSeconds(2)
        fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 1)
        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        val grinding = fixture.coordinator.state.value.phase
        assertTrue(grinding is GrindSessionCoordinator.Phase.Grinding)
        assertEquals(clock, (grinding as GrindSessionCoordinator.Phase.Grinding).startedAt)

        clock = clock.plusSeconds(5)
        fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertEquals(GrindSessionCoordinator.Phase.Idle, fixture.coordinator.state.value.phase)
        assertEquals(1, fixture.records.size)
        assertEquals(clock.minusSeconds(5).toEpochMilli(), fixture.records.single().startedAt)
        assertEquals(clock.toEpochMilli(), fixture.records.single().endedAt)
        assertTrue(fixture.coordinator.state.value.showsQuickCapture)
        fixture.close()
    }

    @Test
    fun mismatchedFinalReadbackNeverUnlocksStart() = runTest {
        val fixture = fixture()
        fixture.transport.installNormalReactions(updateServoReadback = false)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        advanceUntilIdle()

        val phase = fixture.coordinator.state.value.phase
        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.PushNotInPlace,
            ),
            phase,
        )
        fixture.coordinator.start()
        runCurrent()
        assertTrue(fixture.transport.operations().none {
            it == FakeGattTransport.Operation.Write(
                Characteristic.BOOT_SIGN,
                BootCommand.SMART_START.rawValue,
            )
        })
        assertTrue(fixture.records.isEmpty())
        fixture.close()
    }

    @Test
    fun unknownStateDuringAdjustmentFailsClosed() = runTest {
        val fixture = fixture()
        fixture.transport.installNormalReactions(adjustmentCycle = false)
        fixture.transport.setOnWrite { characteristic, value ->
            when (characteristic) {
                Characteristic.TARGET_ANGLE ->
                    fixture.transport.setReadValue(Characteristic.SERVO_ANGLE, value)
                Characteristic.MOTOR_RPM ->
                    fixture.transport.setReadValue(Characteristic.MOTOR_RPM, value)
                Characteristic.FEED_RPM ->
                    fixture.transport.setReadValue(Characteristic.FEED_RPM, value)
                Characteristic.BOOT_SIGN -> if (value == BootCommand.APPLY_TARGET.rawValue) {
                    fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 2)
                    fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 2)
                }
                else -> Unit
            }
        }
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()

        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.ReadyStatePending,
            ),
            fixture.coordinator.state.value.phase,
        )
        assertFalse(fixture.coordinator.isReadyForStart)
        fixture.coordinator.start()
        runCurrent()
        assertTrue(fixture.transport.operations().none {
            it is FakeGattTransport.Operation.Write &&
                it.characteristic == Characteristic.BOOT_SIGN && it.value == BootCommand.SMART_START.rawValue
        })
        fixture.close()
    }

    @Test
    fun physicalOnlySessionIsDisplayedButNeverRecorded() = runTest {
        val fixture = fixture()
        fixture.coordinator.connect()
        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertTrue(fixture.coordinator.isPhysicalSessionActive)

        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertFalse(fixture.coordinator.isPhysicalSessionActive)
        assertTrue(fixture.records.isEmpty())
        assertFalse(fixture.coordinator.state.value.showsQuickCapture)
        fixture.close()
    }

    @Test
    fun multiStepReconnectRestoresSnapshotWithoutAutomaticWrites() = runTest {
        val first = fixture()
        first.transport.installNormalReactions(startOnCommand = true)
        first.coordinator.connect()
        first.coordinator.beginPreparation(plan(2), context)
        first.coordinator.synchronizePreparedParameters()
        runCurrent()
        first.coordinator.start()
        runCurrent()
        assertTrue(first.coordinator.state.value.phase is GrindSessionCoordinator.Phase.Grinding)

        clock = clock.plusSeconds(4)
        first.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
        first.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        assertEquals(1, first.coordinator.state.value.multiStepRun?.outcomes?.size)
        assertTrue(
            first.coordinator.state.value.multiStepRun?.transition
                is MultiStepRunState.Transition.Waiting,
        )

        first.transport.simulateDisconnect()
        runCurrent()
        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.GrinderNotConnected,
            ),
            first.coordinator.state.value.phase,
        )
        assertEquals(
            MultiStepRunState.Transition.AwaitingContinuation,
            first.coordinator.state.value.multiStepRun?.transition,
        )

        val second = fixture()
        second.transport.installNormalReactions(startOnCommand = true)
        second.coordinator.connect()
        second.coordinator.restorePreparation(first.coordinator)
        second.transport.clearOperations()
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.ReadyResyncRequired,
            ),
            second.coordinator.state.value.phase,
        )
        assertTrue(second.transport.operations().none { it is FakeGattTransport.Operation.Write })
        assertEquals(1, second.coordinator.state.value.multiStepRun?.outcomes?.size)
        assertEquals(2, second.coordinator.state.value.multiStepRun?.plan?.steps?.size)

        second.coordinator.retryPreparation()
        runCurrent()
        assertTrue(second.transport.operations().none { it is FakeGattTransport.Operation.Write })
        advanceTimeBy(2_999)
        runCurrent()
        assertTrue(second.transport.operations().none { it is FakeGattTransport.Operation.Write })
        advanceTimeBy(1)
        runCurrent()
        assertTrue(second.transport.operations().none {
            it is FakeGattTransport.Operation.Write && it.characteristic == Characteristic.TARGET_ANGLE
        })
        advanceTimeBy(2_999)
        runCurrent()
        assertTrue(second.transport.operations().none {
            it is FakeGattTransport.Operation.Write && it.characteristic == Characteristic.TARGET_ANGLE
        })
        advanceTimeBy(1)
        runCurrent()
        assertTrue(second.transport.operations().any {
            it is FakeGattTransport.Operation.Write && it.characteristic == Characteristic.TARGET_ANGLE
        })
        assertTrue(second.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)

        first.close()
        second.close()
    }

    @Test
    fun nonIdleNotificationBreaksThreeSecondGateAndRequiresContinuation() = runTest {
        val fixture = fixture()
        fixture.transport.installNormalReactions(startOnCommand = true)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(2), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        fixture.coordinator.start()
        runCurrent()
        fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()
        fixture.transport.clearOperations()

        advanceTimeBy(1_000)
        fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 1)
        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.ReadyResyncRequired,
            ),
            fixture.coordinator.state.value.phase,
        )
        assertEquals(
            MultiStepRunState.Transition.AwaitingContinuation,
            fixture.coordinator.state.value.multiStepRun?.transition,
        )
        assertTrue(fixture.transport.operations().none { it is FakeGattTransport.Operation.Write })
        fixture.close()
    }

    @Test
    fun alreadyInPlaceParametersPerformZeroWritesAndOfflineReadyStaysStartable() = runTest {
        val fixture = fixture()
        fixture.transport.setReadValues(
            mapOf(
                Characteristic.SYSTEM_STATE to 0,
                Characteristic.SERVO_ANGLE to 830,
                Characteristic.MOTOR_RPM to 1200,
                Characteristic.FEED_RPM to 88,
            ),
        )
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()

        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)
        assertTrue(fixture.coordinator.state.value.parametersAlreadyInPlace)
        assertTrue(fixture.transport.operations().none { it is FakeGattTransport.Operation.Write })

        fixture.transport.simulateDisconnect()
        runCurrent()
        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)
        assertTrue(fixture.coordinator.isReadyForStart)
        fixture.close()
    }

    @Test
    fun parameterWriteUnknownReconnectsReadOnlyAndNeverReplaysWrite() = runTest {
        val replacement = FakeGattTransport()
        replacement.setReadValues(
            mapOf(
                Characteristic.SYSTEM_STATE to 0,
                Characteristic.SERVO_ANGLE to 830,
                Characteristic.MOTOR_RPM to 1200,
                Characteristic.FEED_RPM to 88,
            ),
        )
        val fixture = fixture { coordinator ->
            replacement.connect()
            coordinator.attach(replacement)
        }
        fixture.transport.installNormalReactions(adjustmentCycle = false)
        fixture.transport.setWriteDelay(Characteristic.TARGET_ANGLE, 5.seconds)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)

        val operation = launch { fixture.coordinator.synchronizePreparedParameters() }
        runCurrent()
        fixture.transport.simulateDisconnect()
        advanceUntilIdle()
        operation.join()

        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)
        assertEquals(
            1,
            fixture.transport.operations().count {
                it == FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830)
            },
        )
        assertTrue(replacement.operations().none { it is FakeGattTransport.Operation.Write })
        assertTrue(fixture.records.isEmpty())
        fixture.close()
        replacement.close()
    }

    @Test
    fun unknownStartThatReadsIdleDoesNotCreateOrClaimSession() = runTest {
        val replacement = FakeGattTransport()
        replacement.setReadValue(Characteristic.SYSTEM_STATE, 0)
        val fixture = fixture { coordinator ->
            replacement.connect()
            coordinator.attach(replacement)
        }
        fixture.transport.installNormalReactions()
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        fixture.transport.setWriteDelay(Characteristic.BOOT_SIGN, 5.seconds)

        val operation = launch { fixture.coordinator.start() }
        runCurrent()
        fixture.transport.simulateDisconnect()
        advanceUntilIdle()
        operation.join()

        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)
        assertEquals(
            GrindSessionCoordinator.SessionFailure.StartUnconfirmed,
            fixture.coordinator.state.value.startError,
        )
        assertEquals(
            1,
            fixture.transport.operations().count {
                it == FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, BootCommand.SMART_START.rawValue)
            },
        )
        assertTrue(replacement.operations().none { it is FakeGattTransport.Operation.Write })
        assertTrue(fixture.records.isEmpty())
        fixture.close()
        replacement.close()
    }

    @Test
    fun sessionRecheckKeepsOriginalStartAndUsesRecoveredIdleAsEnd() = runTest {
        var replacement: FakeGattTransport? = null
        val fixture = fixture { coordinator ->
            val next = replacement ?: throw TransportException.DeviceNotFound
            next.connect()
            coordinator.attach(next)
        }
        fixture.transport.installNormalReactions(startOnCommand = true)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        fixture.coordinator.start()
        runCurrent()
        val originalPhase = fixture.coordinator.state.value.phase
        assertTrue(originalPhase is GrindSessionCoordinator.Phase.Grinding)
        val originalStart = (originalPhase as GrindSessionCoordinator.Phase.Grinding).startedAt

        clock = clock.plusSeconds(4)
        fixture.transport.simulateDisconnect()
        advanceUntilIdle()
        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.Grinding)
        assertEquals(originalStart, (fixture.coordinator.state.value.phase as GrindSessionCoordinator.Phase.Grinding).startedAt)
        assertEquals(
            GrindSessionCoordinator.SessionFailure.SessionUnconfirmed,
            fixture.coordinator.state.value.sessionResultError,
        )
        assertTrue(fixture.records.isEmpty())

        val recovered = FakeGattTransport()
        recovered.setReadValue(Characteristic.SYSTEM_STATE, 0)
        replacement = recovered
        clock = clock.plusSeconds(5)
        fixture.coordinator.recheckSessionResult()
        runCurrent()

        assertEquals(1, fixture.records.size)
        assertEquals(originalStart.toEpochMilli(), fixture.records.single().startedAt)
        assertEquals(clock.toEpochMilli(), fixture.records.single().endedAt)
        assertTrue(recovered.operations().none { it is FakeGattTransport.Operation.Write })
        fixture.close()
        recovered.close()
    }

    @Test
    fun unknownStartThatReadsRunningConfirmsOriginalSessionWithoutReplay() = runTest {
        val replacement = FakeGattTransport()
        replacement.setReadValue(Characteristic.SYSTEM_STATE, 1)
        val fixture = fixture { coordinator ->
            replacement.connect()
            coordinator.attach(replacement)
        }
        fixture.transport.installNormalReactions()
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        fixture.transport.setWriteDelay(Characteristic.BOOT_SIGN, 5.seconds)

        val operation = launch { fixture.coordinator.start() }
        runCurrent()
        fixture.transport.simulateDisconnect()
        advanceUntilIdle()
        operation.join()

        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.Grinding)
        assertEquals(
            1,
            fixture.transport.operations().count {
                it == FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, BootCommand.SMART_START.rawValue)
            },
        )
        assertTrue(replacement.operations().none { it is FakeGattTransport.Operation.Write })
        assertTrue(fixture.records.isEmpty())
        fixture.close()
        replacement.close()
    }

    @Test
    fun unknownStopThatReadsIdleCompletesManualSessionWithoutReplay() = runTest {
        val replacement = FakeGattTransport()
        replacement.setReadValue(Characteristic.SYSTEM_STATE, 0)
        val fixture = fixture { coordinator ->
            replacement.connect()
            coordinator.attach(replacement)
        }
        fixture.transport.installNormalReactions(startOnCommand = true)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        fixture.coordinator.start()
        runCurrent()
        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.Grinding)
        fixture.transport.setWriteDelay(Characteristic.BOOT_SIGN, 5.seconds)

        val operation = launch { fixture.coordinator.stop() }
        runCurrent()
        fixture.transport.simulateDisconnect()
        advanceUntilIdle()
        operation.join()

        assertEquals(GrindSessionCoordinator.Phase.Idle, fixture.coordinator.state.value.phase)
        assertEquals(1, fixture.records.size)
        assertTrue(fixture.records.single().manuallyStopped)
        assertEquals(
            1,
            fixture.transport.operations().count {
                it == FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, BootCommand.STOP.rawValue)
            },
        )
        assertTrue(replacement.operations().none { it is FakeGattTransport.Operation.Write })
        fixture.close()
        replacement.close()
    }

    @Test
    fun adjustmentPollingRecoversAfterTwoTransientReadFailures() = runTest {
        val fixture = fixture()
        fixture.transport.installStalledAdjustment()
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        assertEquals(GrindSessionCoordinator.Phase.Sending, fixture.coordinator.state.value.phase)

        fixture.transport.setReadFailures(setOf(Characteristic.SYSTEM_STATE))
        fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(GrindSessionCoordinator.Phase.Sending, fixture.coordinator.state.value.phase)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(GrindSessionCoordinator.Phase.Sending, fixture.coordinator.state.value.phase)
        fixture.transport.setReadFailures(emptySet())
        advanceTimeBy(300)
        advanceUntilIdle()

        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)
        fixture.close()
    }

    @Test
    fun finalDecodeFailureEndsAsPushUnconfirmedAfterThreeChecks() = runTest {
        val fixture = fixture()
        fixture.transport.setOnWrite { characteristic, value ->
            when (characteristic) {
                Characteristic.TARGET_ANGLE ->
                    fixture.transport.setReadValue(Characteristic.SERVO_ANGLE, value)
                Characteristic.MOTOR_RPM ->
                    fixture.transport.setReadValue(Characteristic.MOTOR_RPM, value)
                Characteristic.FEED_RPM ->
                    fixture.transport.setReadValue(Characteristic.FEED_RPM, value)
                Characteristic.BOOT_SIGN -> if (value == BootCommand.APPLY_TARGET.rawValue) {
                    fixture.transport.setRawReadData(Characteristic.SERVO_ANGLE, byteArrayOf(1))
                    fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 1)
                    fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
                    fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
                    fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
                }
                else -> Unit
            }
        }
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        advanceUntilIdle()

        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.PushUnconfirmed,
            ),
            fixture.coordinator.state.value.phase,
        )
        assertEquals(
            4,
            fixture.transport.operations().count { it is FakeGattTransport.Operation.Write },
        )
        fixture.close()
    }

    @Test
    fun deletionGuardCoversPreparationAndReadyPhases() = runTest {
        val fixture = fixture()
        fixture.transport.installNormalReactions()
        assertFalse(fixture.coordinator.hasActiveOperation)

        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        assertEquals(GrindSessionCoordinator.Phase.AwaitingSync, fixture.coordinator.state.value.phase)
        assertTrue(fixture.coordinator.hasActiveOperation)

        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        assertTrue(fixture.coordinator.state.value.phase is GrindSessionCoordinator.Phase.ReadyToStart)
        assertTrue(fixture.coordinator.hasActiveOperation)

        fixture.coordinator.cancelPreparation()
        assertFalse(fixture.coordinator.hasActiveOperation)
        fixture.close()
    }

    @Test
    fun deletionGuardAllowsFailureButStillProtectsPhysicalGrinding() = runTest {
        val fixture = fixture()
        fixture.transport.installNormalReactions(updateServoReadback = false)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(), context)
        fixture.coordinator.synchronizePreparedParameters()
        advanceUntilIdle()

        assertEquals(
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.PushNotInPlace,
            ),
            fixture.coordinator.state.value.phase,
        )
        assertFalse(fixture.coordinator.hasActiveOperation)

        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        runCurrent()
        assertTrue(fixture.coordinator.isPhysicalSessionActive)
        assertTrue(fixture.coordinator.hasActiveOperation)
        fixture.close()
    }

    @Test
    fun deletionGuardReleasesStartedMultiStepRunOnlyAfterFinish() = runTest {
        val fixture = fixture(recordingEnabled = false)
        fixture.transport.installNormalReactions(startOnCommand = true)
        fixture.coordinator.connect()
        fixture.coordinator.beginPreparation(plan(2), context)
        fixture.coordinator.synchronizePreparedParameters()
        runCurrent()
        fixture.coordinator.start()
        runCurrent()
        fixture.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
        fixture.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        runCurrent()

        assertTrue(
            fixture.coordinator.state.value.multiStepRun?.transition
                is MultiStepRunState.Transition.Waiting,
        )
        assertTrue(fixture.coordinator.hasActiveOperation)

        fixture.coordinator.endRemainingSteps()
        advanceUntilIdle()
        assertTrue(
            fixture.coordinator.state.value.multiStepRun?.transition
                is MultiStepRunState.Transition.Finished,
        )
        assertFalse(fixture.coordinator.hasActiveOperation)
        fixture.close()
    }

    private var clock: Instant = Instant.parse("2026-01-01T00:00:00Z")

    private val context = RecordFactory.ConfigContext(
        configName = "Latte standard",
        drinkName = "Latte",
        grinderName = "Kitchen",
        referenceDoseGrams = 18.0,
    )

    private fun plan(count: Int = 1) = GrindStepPlan.of(
        List(count) { index -> GrindStep.DEFAULT.copy(grind = 830 + index * 10) },
    )

    private fun TestScope.fixture(
        recordingEnabled: Boolean = true,
        onDemandConnection: (suspend (GrindSessionCoordinator) -> Unit)? = null,
    ): Fixture {
        val transport = FakeGattTransport()
        val records = mutableListOf<GrindRecord>()
        lateinit var coordinator: GrindSessionCoordinator
        coordinator = GrindSessionCoordinator(
            transport = transport,
            recordSink = SessionRecordSink { record -> records.add(record); record },
            contextProvider = { context },
            isRecordingEnabled = { recordingEnabled },
            ensureConnection = onDemandConnection?.let { handler -> { handler(coordinator) } },
            now = { clock },
            scope = this,
        )
        return Fixture(transport, coordinator, records)
    }

    private fun Fixture.close() {
        coordinator.close()
        transport.close()
    }

    private fun FakeGattTransport.installStalledAdjustment() {
        setOnWrite { characteristic, value ->
            when (characteristic) {
                Characteristic.TARGET_ANGLE -> setReadValue(Characteristic.SERVO_ANGLE, value)
                Characteristic.MOTOR_RPM -> setReadValue(Characteristic.MOTOR_RPM, value)
                Characteristic.FEED_RPM -> setReadValue(Characteristic.FEED_RPM, value)
                Characteristic.BOOT_SIGN -> if (value == BootCommand.APPLY_TARGET.rawValue) {
                    setReadValue(Characteristic.SYSTEM_STATE, 1)
                    simulateNotification(Characteristic.SYSTEM_STATE, 1)
                }
                else -> Unit
            }
        }
    }

    private fun FakeGattTransport.installNormalReactions(
        updateServoReadback: Boolean = true,
        adjustmentCycle: Boolean = true,
        startOnCommand: Boolean = false,
    ) {
        setOnWrite { characteristic, value ->
            when (characteristic) {
                Characteristic.TARGET_ANGLE -> if (updateServoReadback) {
                    setReadValue(Characteristic.SERVO_ANGLE, value)
                }
                Characteristic.MOTOR_RPM -> setReadValue(Characteristic.MOTOR_RPM, value)
                Characteristic.FEED_RPM -> setReadValue(Characteristic.FEED_RPM, value)
                Characteristic.BOOT_SIGN -> when (value) {
                    BootCommand.APPLY_TARGET.rawValue -> if (adjustmentCycle) {
                        setReadValue(Characteristic.SYSTEM_STATE, 1)
                        simulateNotification(Characteristic.SYSTEM_STATE, 1)
                        setReadValue(Characteristic.SYSTEM_STATE, 0)
                        simulateNotification(Characteristic.SYSTEM_STATE, 0)
                    }
                    BootCommand.SMART_START.rawValue -> if (startOnCommand) {
                        setReadValue(Characteristic.SYSTEM_STATE, 1)
                        simulateNotification(Characteristic.SYSTEM_STATE, 1)
                    }
                }
                else -> Unit
            }
        }
    }

    private data class Fixture(
        val transport: FakeGattTransport,
        val coordinator: GrindSessionCoordinator,
        val records: MutableList<GrindRecord>,
    )
}
