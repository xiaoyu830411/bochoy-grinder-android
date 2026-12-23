package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** PROTOCOL.md §2 and DECISIONS.md §4: prefix discovery and post-connect service validation. */
class CrystalDiscoveryTest {

    @Test
    fun `matches CRYSTAL- prefix case sensitively at start of name`() {
        assertTrue(CrystalDiscovery.isCrystalDevice("CRYSTAL-E57C"))
        assertTrue(CrystalDiscovery.isCrystalDevice("CRYSTAL-E580"))
        assertTrue(CrystalDiscovery.isCrystalDevice("CRYSTAL-0000"))
        assertTrue(CrystalDiscovery.isCrystalDevice("CRYSTAL-"))

        assertFalse(CrystalDiscovery.isCrystalDevice("Bose SoundLink"))
        assertFalse(CrystalDiscovery.isCrystalDevice("crystal-e57c"))
        assertFalse(CrystalDiscovery.isCrystalDevice("X-CRYSTAL-E57C"))
        assertFalse(CrystalDiscovery.isCrystalDevice(""))
        assertFalse(CrystalDiscovery.isCrystalDevice("   CRYSTAL-E57C"))
        assertFalse(CrystalDiscovery.isCrystalDevice(null))
    }

    @Test
    fun `service validation requires CRYSTAL service case insensitively`() {
        assertTrue(CrystalDiscovery.hasCrystalService(listOf("180F", CrystalGATT.SERVICE_UUID)))
        assertTrue(CrystalDiscovery.hasCrystalService(listOf(CrystalGATT.SERVICE_UUID.uppercase())))
        assertFalse(CrystalDiscovery.hasCrystalService(listOf("180F")))
        assertFalse(CrystalDiscovery.hasCrystalService(emptyList()))
    }

    @Test
    fun `only SYSTEM_STATE is required among characteristics`() {
        val withoutState = Characteristic.entries.filter { it != Characteristic.SYSTEM_STATE }.map { it.uuid }
        assertEquals(
            listOf(Characteristic.SYSTEM_STATE),
            CrystalDiscovery.missingRequiredCharacteristics(withoutState),
        )
        assertEquals(
            emptyList<Characteristic>(),
            CrystalDiscovery.missingRequiredCharacteristics(listOf(Characteristic.SYSTEM_STATE.uuid.uppercase())),
        )
    }
}
