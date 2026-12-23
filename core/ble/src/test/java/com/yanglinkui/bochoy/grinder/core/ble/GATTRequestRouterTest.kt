package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GATTRequestRouterTest {

    private val GATTRequestRouter.gen: Long get() = currentGeneration()

    @Test
    fun `keeps exactly one outstanding GATT operation and runs queued operations in FIFO order`() = runTest {
        val router = GATTRequestRouter(this)
        router.beginGeneration()
        val started = mutableListOf<Int>()

        val first = async {
            router.executeWrite(Characteristic.TARGET_ANGLE, router.gen) {
                started.add(1)
                true
            }
        }
        val second = async {
            router.executeWrite(Characteristic.BOOT_SIGN, router.gen) {
                started.add(2)
                true
            }
        }
        runCurrent()
        assertEquals(listOf(1), started)
        assertEquals(1, router.activeCount)
        assertEquals(2, router.pendingCount)

        router.handleCharacteristicWrite(Characteristic.TARGET_ANGLE, null, router.gen)
        runCurrent()
        assertEquals(listOf(1, 2), started)
        assertTrue(first.isCompleted)
        assertFalse(second.isCompleted)

        router.handleCharacteristicWrite(Characteristic.BOOT_SIGN, null, router.gen)
        second.await()
        assertEquals(0, router.pendingCount)
    }

    @Test
    fun `read responses complete reads while characteristic changes go to notification stream`() = runTest {
        val notifications = mutableListOf<GATTNotification>()
        val router = GATTRequestRouter(this, onNotification = { c, d -> notifications.add(GATTNotification(c, d)) })
        router.beginGeneration()

        val read = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
        runCurrent()

        // A notification arriving while a read is outstanding must not complete the read.
        router.handleNotification(Characteristic.SYSTEM_STATE, byteArrayOf(0x00, 0x01), router.gen)
        runCurrent()
        assertFalse(read.isCompleted)
        assertEquals(1, notifications.size)

        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0x00, 0x00), null, router.gen)
        assertEquals(0, CrystalCodec.decode(read.await()))
        assertEquals(1, notifications.size)
    }

    @Test
    fun `descriptor writes route to pending notify operation`() = runTest {
        val router = GATTRequestRouter(this)
        router.beginGeneration()
        val notify = async { router.executeDescriptorWrite(Characteristic.SYSTEM_STATE, router.gen) { true } }
        runCurrent()
        assertFalse(notify.isCompleted)
        router.handleDescriptorWrite(Characteristic.SYSTEM_STATE, null, router.gen)
        notify.await()
        assertEquals(0, router.pendingCount)
    }

    @Test
    fun `mismatched characteristic callback and stale generation are ignored`() = runTest {
        val router = GATTRequestRouter(this)
        router.beginGeneration()
        val write = async { router.executeWrite(Characteristic.MOTOR_RPM, router.gen) { true } }
        runCurrent()

        router.handleCharacteristicWrite(Characteristic.FEED_RPM, null, router.gen)
        router.handleCharacteristicWrite(Characteristic.MOTOR_RPM, null, router.gen - 1)
        runCurrent()
        assertFalse(write.isCompleted)

        router.handleCharacteristicWrite(Characteristic.MOTOR_RPM, null, router.gen)
        write.await()
        assertTrue(write.isCompleted)
    }

    @Test
    fun `read and write fail with Timeout after five seconds without callback`() = runTest {
        supervisorScope {
            val router = GATTRequestRouter(this, onStaleCallback = {})
            router.beginGeneration()
            val read = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
            runCurrent()
            advanceTimeBy(4999)
            runCurrent()
            assertFalse(read.isCompleted)
            advanceTimeBy(2)
            runCurrent()
            try {
                read.await()
                fail("expected Timeout")
            } catch (e: TransportException.Timeout) {
                assertEquals(0, router.pendingCount)
            }

            val write = async { router.executeWrite(Characteristic.BOOT_SIGN, router.gen) { true } }
            runCurrent()
            advanceTimeBy(5001)
            runCurrent()
            try {
                write.await()
                fail("expected Timeout")
            } catch (e: TransportException.Timeout) {
                assertEquals(0, router.pendingCount)
            }
        }
    }

    @Test
    fun `synchronous rejection from BluetoothGatt fails immediately`() = runTest {
        val router = GATTRequestRouter(this)
        router.beginGeneration()
        try {
            router.executeWrite(Characteristic.BOOT_SIGN, router.gen) { false }
            fail("expected failure")
        } catch (e: TransportException.OperationFailed) {
            assertEquals(0, router.pendingCount)
        }
    }

    @Test
    fun `close fails pending and queued operations and ignores late callbacks`() = runTest {
        supervisorScope {
            val notifications = mutableListOf<GATTNotification>()
            val router = GATTRequestRouter(this, onNotification = { c, d -> notifications.add(GATTNotification(c, d)) })
            router.beginGeneration()
            val first = async { router.executeWrite(Characteristic.BOOT_SIGN, router.gen) { true } }
            val queued = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
            runCurrent()

            router.close(TransportException.Disconnected)
            for (deferred in listOf(first, queued)) {
                try {
                    deferred.await()
                    fail("expected Disconnected")
                } catch (_: TransportException.Disconnected) {
                }
            }

            router.handleCharacteristicWrite(Characteristic.BOOT_SIGN, null, router.gen)
            router.handleNotification(Characteristic.SYSTEM_STATE, byteArrayOf(0x00, 0x01), router.gen)
            assertTrue(notifications.isEmpty())

            try {
                router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true }
                fail("expected Disconnected")
            } catch (_: TransportException.Disconnected) {
            }
        }
    }

    @Test
    fun `cancelling a queued write removes it before native submission`() = runTest {
        val router = GATTRequestRouter(this)
        router.beginGeneration()
        var writeCalls = 0
        val read = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
        val queuedWrite = async {
            router.executeWrite(Characteristic.BOOT_SIGN, router.gen) {
                writeCalls++
                true
            }
        }
        runCurrent()
        assertEquals(2, router.pendingCount)

        queuedWrite.cancelAndJoin()
        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0, 0), null, router.gen)
        runCurrent()

        assertEquals(0, CrystalCodec.decode(read.await()))
        assertEquals(0, writeCalls)
        assertEquals(0, router.pendingCount)
    }

    @Test
    fun `timed out same-slot response cannot complete a newer request`() = runTest {
        supervisorScope {
        val router = GATTRequestRouter(this, onStaleCallback = {})
        router.beginGeneration()
        var readCalls = 0
        val first = async {
            router.executeRead(Characteristic.SYSTEM_STATE, router.gen) {
                readCalls++
                true
            }
        }
        runCurrent()
        advanceTimeBy(5001)
        runCurrent()
        try {
            first.await()
            fail("expected Timeout")
        } catch (_: TransportException.Timeout) {
        }

        val blocked = async {
            router.executeRead(Characteristic.SYSTEM_STATE, router.gen) {
                readCalls++
                true
            }
        }
        runCurrent()
        try {
            blocked.await()
            fail("same slot must reconnect or drain the old response")
        } catch (_: TransportException.Disconnected) {
        }
        assertEquals(1, readCalls)

        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0, 1), null, router.gen)
        val next = async {
            router.executeRead(Characteristic.SYSTEM_STATE, router.gen) {
                readCalls++
                true
            }
        }
        runCurrent()
        assertFalse(next.isCompleted)
        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0, 0), null, router.gen)
        assertEquals(0, CrystalCodec.decode(next.await()))
        assertEquals(2, readCalls)
        }
    }

    @Test
    fun `completed request timer cannot kill a later same-characteristic read`() = runTest {
        val router = GATTRequestRouter(this)
        router.beginGeneration()
        val first = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
        runCurrent()
        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0, 0), null, router.gen)
        first.await()

        advanceTimeBy(3000)
        val second = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
        runCurrent()
        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0, 1), null, router.gen)
        assertEquals(1, CrystalCodec.decode(second.await()))

        advanceTimeBy(5001)
        val third = async { router.executeRead(Characteristic.SYSTEM_STATE, router.gen) { true } }
        runCurrent()
        advanceTimeBy(4999)
        runCurrent()
        assertFalse(third.isCompleted)
        router.handleCharacteristicRead(Characteristic.SYSTEM_STATE, byteArrayOf(0, 0), null, router.gen)
        third.await()
    }
}
