package com.yanglinkui.bochoy.grinder.core.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PROTOCOL.md §6.1 and §10.5: only 0 is known safe idle; undefined values stay unknown. */
class GrinderSystemStateTest {

    @Test
    fun `zero maps to idle and is the only known safe idle`() {
        val state = GrinderSystemState.fromRawValue(0)
        assertEquals(GrinderSystemState.Idle, state)
        assertTrue(state.isKnownSafeIdle)
        assertEquals(0, state.rawValue)
    }

    @Test
    fun `one maps to grinding and is not idle`() {
        val state = GrinderSystemState.fromRawValue(1)
        assertEquals(GrinderSystemState.Grinding, state)
        assertFalse(state.isKnownSafeIdle)
        assertEquals(1, state.rawValue)
    }

    @Test
    fun `undefined raw values map to unknown preserving raw value and never idle`() {
        for (raw in listOf(2, 3, 4, 5, 100, 255, 830, 1500, 32768, 65535)) {
            val state = GrinderSystemState.fromRawValue(raw)
            assertEquals(GrinderSystemState.Unknown(raw), state)
            assertFalse("raw=$raw must never be idle", state.isKnownSafeIdle)
            assertEquals(raw, state.rawValue)
        }
    }

    @Test
    fun `notification bytes decode big-endian and discard wrong length`() {
        assertEquals(GrinderSystemState.Grinding, GrinderSystemState.fromBytes(byteArrayOf(0x00, 0x01)))
        assertEquals(GrinderSystemState.Idle, GrinderSystemState.fromBytes(byteArrayOf(0x00, 0x00)))
        assertEquals(GrinderSystemState.Unknown(2), GrinderSystemState.fromBytes(byteArrayOf(0x00, 0x02)))
        assertEquals(GrinderSystemState.Unknown(830), GrinderSystemState.fromBytes(byteArrayOf(0x03, 0x3E)))

        assertNull(GrinderSystemState.fromBytes(byteArrayOf()))
        assertNull(GrinderSystemState.fromBytes(byteArrayOf(0x00)))
        assertNull(GrinderSystemState.fromBytes(byteArrayOf(0x00, 0x00, 0x00)))
    }
}
