package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LoggingGATTTransportTest {

    @Test
    fun `write success logs characteristic UUID and payload`() = runTest {
        val fake = FakeGattTransport()
        val log = DiagnosticLog()
        val transport = LoggingGATTTransport(fake, log)

        transport.writeWithResponse(byteArrayOf(0x00, 0x05), Characteristic.BOOT_SIGN)

        val entries = log.entries()
        assertEquals(2, entries.size)
        assertEquals(listOf("GATT_WRITE", "GATT_WRITE"), entries.map { it.category })
        assertEquals(listOf(DiagnosticLog.Level.DEBUG, DiagnosticLog.Level.INFO), entries.map { it.level })
        assertTrue(entries[0].message.contains("started characteristic=BOOT_SIGN"))
        assertTrue(entries[1].message.contains("succeeded characteristic=BOOT_SIGN"))
        for (entry in entries) {
            assertTrue(entry.message.contains(Characteristic.BOOT_SIGN.uuid))
            assertTrue(entry.message.contains("bytes=00 05"))
        }
    }

    @Test
    fun `read success logs returned bytes and failure logs error and rethrows`() = runTest {
        val fake = FakeGattTransport()
        val log = DiagnosticLog()
        val transport = LoggingGATTTransport(fake, log)

        fake.setReadValue(Characteristic.SERVO_ANGLE, 0x0304)
        assertEquals(0x0304, CrystalCodec.decode(transport.read(Characteristic.SERVO_ANGLE)))

        fake.setReadFailures(setOf(Characteristic.SYSTEM_STATE))
        try {
            transport.read(Characteristic.SYSTEM_STATE)
            fail("expected failure")
        } catch (_: FakeGattTransport.FakeTransportException) {
        }

        val entries = log.entries()
        assertEquals(4, entries.size)
        assertEquals(DiagnosticLog.Level.INFO, entries[1].level)
        assertTrue(entries[1].message.contains("bytes=03 04"))
        assertEquals(DiagnosticLog.Level.DEBUG, entries[2].level)
        assertEquals(DiagnosticLog.Level.ERROR, entries[3].level)
        assertTrue(entries[3].message.contains("failed characteristic=SYSTEM_STATE"))
        assertTrue(entries[3].message.contains("READ_FAILED"))
    }

    @Test
    fun `subscription logs enabled flag and failure`() = runTest {
        val fake = FakeGattTransport()
        val log = DiagnosticLog()
        val transport = LoggingGATTTransport(fake, log)

        transport.setNotify(true, Characteristic.SYSTEM_STATE)
        transport.setNotify(false, Characteristic.SYSTEM_STATE)
        fake.setSubscribeFailures(setOf(Characteristic.MOTOR_RPM))
        try {
            transport.setNotify(true, Characteristic.MOTOR_RPM)
            fail("expected failure")
        } catch (_: FakeGattTransport.FakeTransportException) {
        }

        val entries = log.entries()
        assertEquals(6, entries.size)
        assertEquals("GATT_NOTIFY", entries[0].category)
        assertTrue(entries[0].message.contains("enabled=true"))
        assertTrue(entries[2].message.contains("enabled=false"))
        assertEquals(DiagnosticLog.Level.ERROR, entries[5].level)
        assertTrue(entries[5].message.contains("SUBSCRIBE_FAILED"))
    }
}
