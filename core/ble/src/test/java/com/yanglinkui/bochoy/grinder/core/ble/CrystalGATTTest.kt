package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.BootCommand
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PROTOCOL.md §3, §5, §10.7: GATT UUIDs, subscriptions, command model, and write validation. */
class CrystalGATTTest {

    @Test
    fun `service and characteristic UUIDs match protocol`() {
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432100", CrystalGATT.SERVICE_UUID)
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432101", Characteristic.MOTOR_RPM.uuid)
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432102", Characteristic.FEED_RPM.uuid)
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432103", Characteristic.BOOT_SIGN.uuid)
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432104", Characteristic.SYSTEM_STATE.uuid)
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432105", Characteristic.SERVO_ANGLE.uuid)
        assertEquals("7fa2d10c-12f3-4b9e-9d77-1a9b65432106", Characteristic.TARGET_ANGLE.uuid)
        assertEquals(6, Characteristic.entries.size)
    }

    @Test
    fun `characteristic reverse lookup is case insensitive and rejects unknown UUIDs`() {
        for (characteristic in Characteristic.entries) {
            assertEquals(characteristic, Characteristic.fromUuid(characteristic.uuid))
            assertEquals(characteristic, Characteristic.fromUuid(characteristic.uuid.uppercase()))
        }
        assertNull(Characteristic.fromUuid("00002a19-0000-1000-8000-00805f9b34fb"))
        assertNull(Characteristic.fromUuid("not-a-uuid"))
    }

    @Test
    fun `required characteristic and subscription sets match DECISIONS section 4`() {
        assertEquals(listOf(Characteristic.SYSTEM_STATE), CrystalGATT.REQUIRED_CHARACTERISTICS)
        assertEquals(listOf(Characteristic.SYSTEM_STATE), CrystalGATT.REQUIRED_SUBSCRIPTIONS)
        assertEquals(
            listOf(
                Characteristic.SERVO_ANGLE,
                Characteristic.MOTOR_RPM,
                Characteristic.TARGET_ANGLE,
                Characteristic.FEED_RPM,
            ),
            CrystalGATT.OPTIONAL_SUBSCRIPTIONS,
        )
    }

    @Test
    fun `valid ranges and read-only semantics match protocol`() {
        assertEquals(0..1500, Characteristic.MOTOR_RPM.validRange)
        assertEquals(0..1500, Characteristic.SERVO_ANGLE.validRange)
        assertEquals(0..1500, Characteristic.TARGET_ANGLE.validRange)
        assertEquals(0..150, Characteristic.FEED_RPM.validRange)
        assertNull(Characteristic.BOOT_SIGN.validRange)
        assertNull(Characteristic.SYSTEM_STATE.validRange)

        assertTrue(Characteristic.MOTOR_RPM.isWritable)
        assertTrue(Characteristic.FEED_RPM.isWritable)
        assertTrue(Characteristic.TARGET_ANGLE.isWritable)
        assertTrue(Characteristic.BOOT_SIGN.isWritable)
        assertFalse(Characteristic.SERVO_ANGLE.isWritable)
        assertFalse(Characteristic.SYSTEM_STATE.isWritable)
    }

    @Test
    fun `only boot commands 1 through 5 are constructible`() {
        assertEquals(BootCommand.MANUAL_START, BootCommand.fromRawValue(1))
        assertEquals(BootCommand.TIMED_START, BootCommand.fromRawValue(2))
        assertEquals(BootCommand.SMART_START, BootCommand.fromRawValue(3))
        assertEquals(BootCommand.STOP, BootCommand.fromRawValue(4))
        assertEquals(BootCommand.APPLY_TARGET, BootCommand.fromRawValue(5))

        for (reserved in listOf(-1, 0, 6, 7, 8, 9, 10, 255, 65535)) {
            assertNull("reserved value $reserved must not construct", BootCommand.fromRawValue(reserved))
            assertFalse("reserved value $reserved must not validate", CrystalGATT.validate(reserved, Characteristic.BOOT_SIGN))
        }
        for (command in BootCommand.entries) {
            assertTrue(CrystalGATT.validate(command.rawValue, Characteristic.BOOT_SIGN))
        }
    }

    @Test
    fun `write validation enforces ranges before transport`() {
        assertTrue(CrystalGATT.validate(0, Characteristic.TARGET_ANGLE))
        assertTrue(CrystalGATT.validate(1500, Characteristic.TARGET_ANGLE))
        assertTrue(CrystalGATT.validate(0, Characteristic.MOTOR_RPM))
        assertTrue(CrystalGATT.validate(1500, Characteristic.MOTOR_RPM))
        assertTrue(CrystalGATT.validate(0, Characteristic.FEED_RPM))
        assertTrue(CrystalGATT.validate(150, Characteristic.FEED_RPM))

        for (invalid in listOf(-1, 1501, 65535)) {
            assertFalse(CrystalGATT.validate(invalid, Characteristic.TARGET_ANGLE))
            assertFalse(CrystalGATT.validate(invalid, Characteristic.MOTOR_RPM))
        }
        for (invalid in listOf(-1, 151, 1500)) {
            assertFalse(CrystalGATT.validate(invalid, Characteristic.FEED_RPM))
        }
    }

    @Test
    fun `SYS_STATE and SERVO_ANGLE can never be written`() {
        for (value in listOf(0, 1, 2, 830, 1500)) {
            assertFalse(CrystalGATT.validate(value, Characteristic.SYSTEM_STATE))
            assertFalse(CrystalGATT.validate(value, Characteristic.SERVO_ANGLE))
        }
    }

    @Test
    fun `GrindParameters validates each native scale`() {
        assertTrue(GrindParameters(grind = 830, motor = 1200, feed = 88).isValid())
        assertFalse(GrindParameters(grind = 1501, motor = 1200, feed = 88).isValid())
        assertFalse(GrindParameters(grind = 830, motor = 1501, feed = 88).isValid())
        assertFalse(GrindParameters(grind = 830, motor = 1200, feed = 151).isValid())
    }
}
