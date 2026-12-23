package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FakeGattTransportTest {

    @Test
    fun `records writes with decoded value and reads scripted values`() = runTest {
        val fake = FakeGattTransport()
        fake.setReadValue(Characteristic.SERVO_ANGLE, 830)
        assertEquals(830, CrystalCodec.decode(fake.read(Characteristic.SERVO_ANGLE)))
        assertEquals(0, CrystalCodec.decode(fake.read(Characteristic.MOTOR_RPM)))

        fake.writeWithResponse(CrystalCodec.encode(830), Characteristic.TARGET_ANGLE)
        assertEquals(
            listOf(
                FakeGattTransport.Operation.Read(Characteristic.SERVO_ANGLE),
                FakeGattTransport.Operation.Read(Characteristic.MOTOR_RPM),
                FakeGattTransport.Operation.Write(Characteristic.TARGET_ANGLE, 830),
            ),
            fake.operations(),
        )
    }

    @Test
    fun `rejects wrong-length writes at transport boundary`() = runTest {
        val fake = FakeGattTransport()
        try {
            fake.writeWithResponse(byteArrayOf(0x01), Characteristic.BOOT_SIGN)
            fail("expected failure")
        } catch (e: FakeGattTransport.FakeTransportException) {
            assertEquals(FakeGattTransport.FakeTransportException.Kind.WRITE_FAILED, e.kind)
        }
    }

    @Test
    fun `write read and subscribe failures are injected per characteristic`() = runTest {
        val fake = FakeGattTransport()
        fake.setWriteFailures(setOf(Characteristic.MOTOR_RPM))
        fake.setReadFailures(setOf(Characteristic.FEED_RPM))
        fake.setSubscribeFailures(setOf(Characteristic.SYSTEM_STATE))

        try {
            fake.writeWithResponse(CrystalCodec.encode(1200), Characteristic.MOTOR_RPM)
            fail("expected write failure")
        } catch (e: FakeGattTransport.FakeTransportException) {
            assertEquals(FakeGattTransport.FakeTransportException.Kind.WRITE_FAILED, e.kind)
        }
        try {
            fake.read(Characteristic.FEED_RPM)
            fail("expected read failure")
        } catch (e: FakeGattTransport.FakeTransportException) {
            assertEquals(FakeGattTransport.FakeTransportException.Kind.READ_FAILED, e.kind)
        }
        try {
            fake.setNotify(true, Characteristic.SYSTEM_STATE)
            fail("expected subscribe failure")
        } catch (e: FakeGattTransport.FakeTransportException) {
            assertEquals(FakeGattTransport.FakeTransportException.Kind.SUBSCRIBE_FAILED, e.kind)
        }
        assertEquals(3, fake.operations().size)
    }

    @Test
    fun `per-characteristic delays suspend using virtual time`() = runTest {
        val fake = FakeGattTransport()
        fake.setWriteDelay(Characteristic.TARGET_ANGLE, 1.seconds)
        fake.setReadDelay(2.seconds)

        var writeDone = false
        val writeJob = launch {
            fake.writeWithResponse(CrystalCodec.encode(830), Characteristic.TARGET_ANGLE)
            writeDone = true
        }
        var readDone = false
        val readJob = launch { fake.read(Characteristic.SERVO_ANGLE); readDone = true }

        runCurrent()
        assertFalse(writeDone)
        assertFalse(readDone)
        advanceTimeBy(1000)
        runCurrent()
        assertTrue(writeDone)
        assertFalse(readDone)
        advanceTimeBy(1000)
        readJob.join()
        assertTrue(readDone)
        writeJob.join()
    }

    @Test
    fun `write and read hooks fire only on success`() = runTest {
        val fake = FakeGattTransport()
        val writes = mutableListOf<Pair<Characteristic, Int>>()
        val reads = mutableListOf<Characteristic>()
        fake.setOnWrite { c, v -> writes.add(c to v) }
        fake.setOnRead { c -> reads.add(c) }

        fake.writeWithResponse(CrystalCodec.encode(3), Characteristic.BOOT_SIGN)
        fake.setWriteFailures(setOf(Characteristic.BOOT_SIGN))
        try {
            fake.writeWithResponse(CrystalCodec.encode(3), Characteristic.BOOT_SIGN)
        } catch (_: FakeGattTransport.FakeTransportException) {
        }
        fake.read(Characteristic.SERVO_ANGLE)

        assertEquals(listOf(Characteristic.BOOT_SIGN to 3), writes)
        assertEquals(listOf(Characteristic.SERVO_ANGLE), reads)
    }

    @Test
    fun `raw read data and raw notifications support malformed length injection`() = runTest {
        val fake = FakeGattTransport()
        fake.setRawReadData(Characteristic.SYSTEM_STATE, byteArrayOf(0x00))
        assertNull(CrystalCodec.decode(fake.read(Characteristic.SYSTEM_STATE)))

        val job = launch {
            val received = fake.notifications.first()
            assertEquals(Characteristic.SERVO_ANGLE, received.characteristic)
            assertEquals(1, received.data.size)
        }
        runCurrent()
        fake.simulateRawNotification(Characteristic.SERVO_ANGLE, byteArrayOf(0x03))
        job.join()
    }

    @Test
    fun `disconnect rejects operations and closes notification stream while reset restores fresh state`() = runTest {
        val fake = FakeGattTransport()
        fake.setReadValue(Characteristic.SERVO_ANGLE, 830)
        assertTrue(fake.isConnected.value)

        var streamCompleted = false
        val collector = launch {
            fake.notifications.collect { }
            streamCompleted = true
        }
        runCurrent()
        fake.disconnect()
        runCurrent()
        assertFalse(fake.isConnected.value)
        assertTrue(streamCompleted)

        try {
            fake.read(Characteristic.SERVO_ANGLE)
            fail("expected NotConnected")
        } catch (_: TransportException.NotConnected) {
        }

        fake.reset()
        assertTrue(fake.isConnected.value)
        assertTrue(fake.operations().isEmpty())
        assertEquals(0, CrystalCodec.decode(fake.read(Characteristic.SERVO_ANGLE)))
        collector.join()
    }
}
