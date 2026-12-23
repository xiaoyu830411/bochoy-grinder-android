package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.BootCommand
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class GrinderControllerTest {

    private val apply = BootCommand.APPLY_TARGET.rawValue
    private val params = GrindParameters(grind = 830, motor = 1200, feed = 88)

    private fun initializedFake(values: Map<Characteristic, Int> = emptyMap()): FakeGattTransport =
        FakeGattTransport().apply { setReadValues(values) }

    @Test
    fun `initialize subscribes required then optional in order then reads state servo target motor feed`() = runTest {
        val fake = initializedFake(
            mapOf(
                Characteristic.SYSTEM_STATE to 1,
                Characteristic.SERVO_ANGLE to 830,
                Characteristic.TARGET_ANGLE to 900,
                Characteristic.MOTOR_RPM to 1200,
                Characteristic.FEED_RPM to 88,
            )
        )
        val controller = GrinderController(fake)
        controller.initialize()

        assertEquals(
            listOf(
                FakeGattTransport.Operation.Subscribe(Characteristic.SYSTEM_STATE, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.SERVO_ANGLE, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.MOTOR_RPM, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.TARGET_ANGLE, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.FEED_RPM, true),
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Read(Characteristic.SERVO_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.TARGET_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.MOTOR_RPM),
                FakeGattTransport.Operation.Read(Characteristic.FEED_RPM),
            ),
            fake.operations(),
        )
        assertEquals(
            GrinderSnapshot(
                state = GrinderSystemState.Grinding,
                currentSetting = 830,
                targetSetting = 900,
                motorRPM = 1200,
                feed = 88,
            ),
            controller.snapshot.value,
        )
    }

    @Test
    fun `required subscription failure aborts initialization before any other op`() = runTest {
        val fake = initializedFake()
        fake.setSubscribeFailures(setOf(Characteristic.SYSTEM_STATE))
        val controller = GrinderController(fake)
        try {
            controller.initialize()
            fail("expected RequiredSubscriptionFailed")
        } catch (e: GrinderControllerException.RequiredSubscriptionFailed) {
            assertEquals(Characteristic.SYSTEM_STATE, e.characteristic)
        }
        assertEquals(listOf(FakeGattTransport.Operation.Subscribe(Characteristic.SYSTEM_STATE, true)), fake.operations())
    }

    @Test
    fun `optional subscription failures are tolerated`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SERVO_ANGLE to 830))
        fake.setSubscribeFailures(setOf(Characteristic.SERVO_ANGLE, Characteristic.FEED_RPM))
        val controller = GrinderController(fake)
        controller.initialize()
        assertEquals(830, controller.snapshot.value.currentSetting)
    }

    @Test
    fun `mandatory SYS_STATE read failure or malformed length aborts initialization`() = runTest {
        val failing = initializedFake()
        failing.setReadFailures(setOf(Characteristic.SYSTEM_STATE))
        try {
            GrinderController(failing).initialize()
            fail("expected read failure")
        } catch (_: FakeGattTransport.FakeTransportException) {
        }

        val malformed = initializedFake()
        malformed.setRawReadData(Characteristic.SYSTEM_STATE, byteArrayOf(0x00))
        try {
            GrinderController(malformed).initialize()
            fail("expected SystemStateUnavailable")
        } catch (_: GrinderControllerException.SystemStateUnavailable) {
        }
    }

    @Test
    fun `valid two-byte unknown SYS_STATE completes initialization as unknown`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 2))
        val controller = GrinderController(fake)
        controller.initialize()
        assertEquals(GrinderSystemState.Unknown(2), controller.snapshot.value.state)
    }

    @Test
    fun `non-state initial reads are independently tolerant and preserve read order`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.MOTOR_RPM to 900, Characteristic.FEED_RPM to 40))
        fake.setReadFailures(setOf(Characteristic.SERVO_ANGLE, Characteristic.TARGET_ANGLE))
        fake.setRawReadData(Characteristic.MOTOR_RPM, byteArrayOf(0x04))
        val controller = GrinderController(fake)
        controller.initialize()

        assertEquals(
            listOf(
                FakeGattTransport.Operation.Subscribe(Characteristic.SYSTEM_STATE, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.SERVO_ANGLE, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.MOTOR_RPM, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.TARGET_ANGLE, true),
                FakeGattTransport.Operation.Subscribe(Characteristic.FEED_RPM, true),
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Read(Characteristic.SERVO_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.TARGET_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.MOTOR_RPM),
                FakeGattTransport.Operation.Read(Characteristic.FEED_RPM),
            ),
            fake.operations(),
        )
        assertEquals(
            GrinderSnapshot(state = GrinderSystemState.Idle, feed = 40),
            controller.snapshot.value,
        )
    }

    @Test
    fun `readSystemState reads fresh state updates snapshot and preserves unknown raw value`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        val controller = GrinderController(fake)
        controller.initialize()
        fake.setReadValues(mapOf(Characteristic.SYSTEM_STATE to 9))
        assertEquals(GrinderSystemState.Unknown(9), controller.readSystemState())
        assertEquals(GrinderSystemState.Unknown(9), controller.snapshot.value.state)
    }

    @Test
    fun `setGrindSetting writes target angle then BOOT_SIGN 5 atomically and validates before transport`() = runTest {
        val fake = FakeGattTransport()
        val controller = GrinderController(fake)
        controller.setGrindSetting(830)
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, apply),
            ),
            fake.operations(),
        )

        fake.clearOperations()
        try {
            controller.setGrindSetting(1501)
            fail("expected InvalidValue")
        } catch (e: GrinderControllerException.InvalidValue) {
            assertEquals(1501, e.value)
            assertEquals(Characteristic.TARGET_ANGLE, e.characteristic)
        }
        assertTrue(fake.operations().isEmpty())
    }

    @Test
    fun `setGrindSetting does not send BOOT_SIGN 5 when target write fails`() = runTest {
        val fake = FakeGattTransport()
        fake.setWriteFailures(setOf(Characteristic.TARGET_ANGLE))
        val controller = GrinderController(fake)
        try {
            controller.setGrindSetting(830)
            fail("expected failure")
        } catch (_: FakeGattTransport.FakeTransportException) {
        }
        assertEquals(listOf(FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830)), fake.operations())
    }

    @Test
    fun `concurrent commands never interleave TF_ANGLE and BOOT_SIGN 5 or start precheck and write`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        fake.setWriteDelay(20.milliseconds)
        val controller = GrinderController(fake)

        val first = async { controller.setGrindSetting(830) }
        advanceTimeBy(5)
        val second = async { controller.start() }
        val third = async { controller.setGrindSetting(900) }
        advanceTimeBy(200)
        first.await()
        second.await()
        third.await()

        assertEquals(
            listOf(
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, apply),
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, BootCommand.SMART_START.rawValue),
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 900),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, apply),
            ),
            fake.operations(),
        )
    }

    @Test
    fun `pushAll sends four writes in protocol order and aborts remaining steps on failure`() = runTest {
        val fake = FakeGattTransport()
        val controller = GrinderController(fake)
        controller.pushAll(params)
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, apply),
                FakeGattTransport.Operation.Write(Characteristic.MOTOR_RPM, 1200),
                FakeGattTransport.Operation.Write(Characteristic.FEED_RPM, 88),
            ),
            fake.operations(),
        )

        val failing = FakeGattTransport()
        failing.setWriteFailures(setOf(Characteristic.MOTOR_RPM))
        try {
            GrinderController(failing).pushAll(830, 1200, 88)
            fail("expected failure")
        } catch (_: FakeGattTransport.FakeTransportException) {
        }
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, apply),
                FakeGattTransport.Operation.Write(Characteristic.MOTOR_RPM, 1200),
            ),
            failing.operations(),
        )
    }

    @Test
    fun `pushAll validates every parameter before any write`() = runTest {
        val fake = FakeGattTransport()
        val controller = GrinderController(fake)
        try {
            controller.pushAll(grind = 830, motor = 1200, feed = 151)
            fail("expected InvalidValue")
        } catch (e: GrinderControllerException.InvalidValue) {
            assertEquals(Characteristic.FEED_RPM, e.characteristic)
        }
        assertTrue(fake.operations().isEmpty())
    }

    @Test
    fun `pushAllForAdjustment prechecks freshly read idle then writes four steps without early readback`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        val controller = GrinderController(fake)
        var adjustmentRegistered = false
        fake.setOnWrite { c, _ ->
            if (c == Characteristic.BOOT_SIGN) assertTrue("adjustment context must exist before BOOT=5", adjustmentRegistered)
        }
        controller.pushAllForAdjustment(params, onParameterAdjustment = { adjustmentRegistered = true })

        assertTrue(adjustmentRegistered)
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Read(Characteristic.SERVO_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.MOTOR_RPM),
                FakeGattTransport.Operation.Read(Characteristic.FEED_RPM),
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, apply),
                FakeGattTransport.Operation.Write(Characteristic.MOTOR_RPM, 1200),
                FakeGattTransport.Operation.Write(Characteristic.FEED_RPM, 88),
            ),
            fake.operations(),
        )
        assertEquals(
            GrinderSnapshot(
                state = GrinderSystemState.Idle,
                currentSetting = 830,
                targetSetting = 830,
                motorRPM = 1200,
                feed = 88,
            ),
            controller.snapshot.value,
        )
    }

    @Test
    fun `pushAllForAdjustment preflight uses servo tolerance and performs zero writes when already in place`() = runTest {
        for (servo in listOf(829, 830, 831)) {
            val fake = initializedFake(
                mapOf(
                    Characteristic.SYSTEM_STATE to 0,
                    Characteristic.SERVO_ANGLE to servo,
                    Characteristic.MOTOR_RPM to 1200,
                    Characteristic.FEED_RPM to 88,
                ),
            )
            var adjustmentRegistered = false
            val outcome = GrinderController(fake).pushAllForAdjustment(
                params,
                onParameterAdjustment = { adjustmentRegistered = true },
            )
            assertEquals(ParameterPushOutcome.AlreadyInPlace(GrinderSystemState.Idle), outcome)
            assertEquals(false, adjustmentRegistered)
            assertEquals(
                listOf(
                    FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                    FakeGattTransport.Operation.Read(Characteristic.SERVO_ANGLE),
                    FakeGattTransport.Operation.Read(Characteristic.MOTOR_RPM),
                    FakeGattTransport.Operation.Read(Characteristic.FEED_RPM),
                ),
                fake.operations(),
            )
        }
    }

    @Test
    fun `pushAllForAdjustment preflight transport and decode failures are not written`() = runTest {
        val transportFailure = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        transportFailure.setReadFailures(setOf(Characteristic.SERVO_ANGLE))
        val transportError = expectNotWritten<GrinderControllerException.ParameterTransportFailed> {
            GrinderController(transportFailure).pushAllForAdjustment(params)
        }
        assertEquals(Characteristic.SERVO_ANGLE, transportError.characteristic)
        assertEquals(2, transportFailure.operations().size)
        assertTrue(transportFailure.operations().none { it is FakeGattTransport.Operation.Write })

        val decodeFailure = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        decodeFailure.setRawReadData(Characteristic.MOTOR_RPM, byteArrayOf(1))
        val decodeError = expectNotWritten<GrinderControllerException.ParameterDecodeFailed> {
            GrinderController(decodeFailure).pushAllForAdjustment(params)
        }
        assertEquals(Characteristic.MOTOR_RPM, decodeError.characteristic)
        assertTrue(decodeFailure.operations().none { it is FakeGattTransport.Operation.Write })
    }

    @Test
    fun `pushAllForAdjustment performs zero writes when freshly read state is busy unknown malformed or unreadable`() = runTest {
        for (stateValue in listOf(1, 2, 65535)) {
            val fake = initializedFake()
            fake.setReadValue(Characteristic.SYSTEM_STATE, stateValue)
            val controller = GrinderController(fake)
            val error = expectNotWritten<GrinderControllerException.UnsafeParameterState> {
                controller.pushAllForAdjustment(params)
            }
            assertEquals(GrinderSystemState.fromRawValue(stateValue), error.state)
            assertEquals(listOf(FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE)), fake.operations())
        }

        val malformed = initializedFake()
        malformed.setRawReadData(Characteristic.SYSTEM_STATE, byteArrayOf(0x00))
        val decodeError = expectNotWritten<GrinderControllerException.ParameterDecodeFailed> {
            GrinderController(malformed).pushAllForAdjustment(params)
        }
        assertEquals(Characteristic.SYSTEM_STATE, decodeError.characteristic)

        val readFail = initializedFake()
        readFail.setReadFailures(setOf(Characteristic.SYSTEM_STATE))
        val transportError = expectNotWritten<GrinderControllerException.ParameterTransportFailed> {
            GrinderController(readFail).pushAllForAdjustment(params)
        }
        assertEquals(Characteristic.SYSTEM_STATE, transportError.characteristic)
        assertEquals(listOf(FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE)), readFail.operations())
    }

    @Test
    fun `pushAllForAdjustment invokes cancellation only when BOOT_SIGN 5 fails`() = runTest {
        val bootFail = initializedFake()
        bootFail.setWriteFailures(setOf(Characteristic.BOOT_SIGN))
        var started = 0
        var cancelled = 0
        val bootError = expectWriteUnknown(GrinderCommandStep.APPLY_ADJUSTMENT) {
            GrinderController(bootFail).pushAllForAdjustment(
                params,
                onParameterAdjustment = { started++ },
                onParameterAdjustmentCancelled = { cancelled++ },
            )
        }
        assertEquals(Characteristic.BOOT_SIGN, (bootError.cause as FakeGattTransport.FakeTransportException).characteristic)
        assertEquals(1, started)
        assertEquals(1, cancelled)

        // BOOT_SIGN=5 already succeeded, so a later MT_RPM failure must NOT cancel the active adjustment context.
        val motorFail = initializedFake()
        motorFail.setWriteFailures(setOf(Characteristic.MOTOR_RPM))
        started = 0
        cancelled = 0
        expectWriteUnknown(GrinderCommandStep.MOTOR_RPM) {
            GrinderController(motorFail).pushAllForAdjustment(
                params,
                onParameterAdjustment = { started++ },
                onParameterAdjustmentCancelled = { cancelled++ },
            )
        }
        assertEquals(1, started)
        assertEquals(0, cancelled)
    }

    @Test
    fun `verifyParameters reads fresh idle then servo motor feed with servo tolerance only`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SERVO_ANGLE to 830, Characteristic.MOTOR_RPM to 1200, Characteristic.FEED_RPM to 88))
        val controller = GrinderController(fake)
        controller.verifyParameters(params)
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Read(Characteristic.SERVO_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.MOTOR_RPM),
                FakeGattTransport.Operation.Read(Characteristic.FEED_RPM),
            ),
            fake.operations(),
        )

        for ((badChar, badValue) in listOf(
            Characteristic.SERVO_ANGLE to 828,
            Characteristic.MOTOR_RPM to 0,
            Characteristic.FEED_RPM to 87,
        )) {
            val mismatchFake = initializedFake(
                mapOf(Characteristic.SERVO_ANGLE to 830, Characteristic.MOTOR_RPM to 1200, Characteristic.FEED_RPM to 88)
            )
            mismatchFake.setReadValue(badChar, badValue)
            try {
                GrinderController(mismatchFake).verifyParameters(params)
                fail("expected NotInPlace for $badChar")
            } catch (e: GrinderControllerException.NotInPlace) {
                assertEquals(badChar, e.characteristic)
                assertEquals(badValue, e.actual)
            }
            assertEquals(4, mismatchFake.operations().size)
        }
    }

    @Test
    fun `verifyParameters rejects malformed readback length rather than treating as zero`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SERVO_ANGLE to 830, Characteristic.MOTOR_RPM to 1200, Characteristic.FEED_RPM to 88))
        fake.setRawReadData(Characteristic.SERVO_ANGLE, byteArrayOf(0x00, 0x00, 0x00))
        try {
            GrinderController(fake).verifyParameters(params)
            fail("expected ParameterDecodeFailed")
        } catch (error: GrinderControllerException.ParameterDecodeFailed) {
            assertEquals(Characteristic.SERVO_ANGLE, error.characteristic)
        }
    }

    @Test
    fun `start prechecks freshly read idle and writes only BOOT_SIGN 3 smart start`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        val controller = GrinderController(fake)
        controller.start()
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, 3),
            ),
            fake.operations(),
        )
    }

    @Test
    fun `start performs zero writes when busy unknown malformed or unreadable and updates known snapshot`() = runTest {
        for (stateValue in listOf(1, 2)) {
            val fake = initializedFake()
            fake.setReadValue(Characteristic.SYSTEM_STATE, stateValue)
            val controller = GrinderController(fake)
            val error = expectNotWritten<GrinderControllerException.UnsafeStartState> {
                controller.start()
            }
            assertEquals(GrinderSystemState.fromRawValue(stateValue), error.state)
            assertEquals(GrinderSystemState.fromRawValue(stateValue), controller.snapshot.value.state)
            assertEquals(listOf(FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE)), fake.operations())
        }

        val malformed = initializedFake()
        malformed.setRawReadData(Characteristic.SYSTEM_STATE, byteArrayOf(0x01))
        expectNotWritten<GrinderControllerException.SystemStateUnavailable> {
            GrinderController(malformed).start()
        }
        assertNull(malformed.operations().filterIsInstance<FakeGattTransport.Operation.Write>().firstOrNull())

        val readFail = initializedFake()
        readFail.setReadFailures(setOf(Characteristic.SYSTEM_STATE))
        val transportError = expectNotWritten<GrinderControllerException.ParameterTransportFailed> {
            GrinderController(readFail).start()
        }
        assertEquals(Characteristic.SYSTEM_STATE, transportError.characteristic)
        assertEquals(listOf(FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE)), readFail.operations())
    }

    @Test
    fun `start write failure still publishes freshly read idle snapshot`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 1))
        val controller = GrinderController(fake)
        assertEquals(GrinderSystemState.Grinding, controller.readSystemState())
        fake.setReadValue(Characteristic.SYSTEM_STATE, 0)
        fake.setWriteFailures(setOf(Characteristic.BOOT_SIGN))

        expectWriteUnknown(GrinderCommandStep.SMART_START) {
            controller.start()
        }
        assertEquals(GrinderSystemState.Idle, controller.snapshot.value.state)
    }

    @Test
    fun `stop freshly confirms running then writes only BOOT_SIGN 4`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 1))
        val controller = GrinderController(fake)
        var stopRequested = false
        val outcome = controller.stop(onStopRequested = { stopRequested = true })
        assertEquals(StopOutcome.StopWritten, outcome)
        assertTrue(stopRequested)
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE),
                FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, 4),
            ),
            fake.operations(),
        )
    }

    @Test
    fun `stop already idle unknown malformed and transport failure never write or mark stop`() = runTest {
        val idle = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 0))
        var stopRequested = false
        assertEquals(
            StopOutcome.AlreadyIdle,
            GrinderController(idle).stop(onStopRequested = { stopRequested = true }),
        )
        assertEquals(false, stopRequested)
        assertEquals(listOf(FakeGattTransport.Operation.Read(Characteristic.SYSTEM_STATE)), idle.operations())

        val unknown = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 7))
        val unsafe = expectNotWritten<GrinderControllerException.UnsafeStopState> {
            GrinderController(unknown).stop(onStopRequested = { stopRequested = true })
        }
        assertEquals(GrinderSystemState.Unknown(7), unsafe.state)

        val malformed = initializedFake()
        malformed.setRawReadData(Characteristic.SYSTEM_STATE, byteArrayOf(1))
        expectNotWritten<GrinderControllerException.SystemStateUnavailable> {
            GrinderController(malformed).stop(onStopRequested = { stopRequested = true })
        }

        val failed = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 1))
        failed.setReadFailures(setOf(Characteristic.SYSTEM_STATE))
        expectNotWritten<GrinderControllerException.ParameterTransportFailed> {
            GrinderController(failed).stop(onStopRequested = { stopRequested = true })
        }
        assertEquals(false, stopRequested)
        for (fake in listOf(unknown, malformed, failed)) {
            assertTrue(fake.operations().none { it is FakeGattTransport.Operation.Write })
        }
    }

    @Test
    fun `stop write failure is unknown after the stop callback`() = runTest {
        val fake = initializedFake(mapOf(Characteristic.SYSTEM_STATE to 1))
        fake.setWriteFailures(setOf(Characteristic.BOOT_SIGN))
        var stopRequested = false
        expectWriteUnknown(GrinderCommandStep.STOP) {
            GrinderController(fake).stop(onStopRequested = { stopRequested = true })
        }
        assertTrue(stopRequested)
    }

    @Test
    fun `controller performs no automatic writes beyond explicit calls`() = runTest {
        val fake = initializedFake()
        val controller = GrinderController(fake)
        controller.initialize()
        val count = fake.operations().size
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(count, fake.operations().size)
    }

    private suspend inline fun <reified T : GrinderControllerException> expectNotWritten(
        block: suspend () -> Unit,
    ): T {
        try {
            block()
            throw AssertionError("expected NotWritten(${T::class.simpleName})")
        } catch (error: GrinderCommandException.NotWritten) {
            val reason = error.error
            if (reason !is T) throw AssertionError("expected ${T::class.simpleName}, got $reason")
            return reason
        }
    }

    private suspend fun expectWriteUnknown(
        step: GrinderCommandStep,
        block: suspend () -> Unit,
    ): GrinderCommandException.WriteUnknown {
        try {
            block()
            throw AssertionError("expected WriteUnknown($step)")
        } catch (error: GrinderCommandException.WriteUnknown) {
            assertEquals(step, error.step)
            return error
        }
    }
}
