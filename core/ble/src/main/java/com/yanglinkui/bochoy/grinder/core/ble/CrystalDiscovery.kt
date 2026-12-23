package com.yanglinkui.bochoy.grinder.core.ble

import java.util.Locale

/**
 * Device discovery and post-connect GATT validation (PROTOCOL.md §2, DECISIONS.md §4).
 */
object CrystalDiscovery {

    /**
     * Broadcast/scan-response local name must start with `CRYSTAL-` (case-sensitive).
     * The name is only a discovery filter, never device authentication.
     */
    fun isCrystalDevice(name: String?): Boolean =
        name?.startsWith(CrystalGATT.DEVICE_NAME_PREFIX) == true

    /** Post-connect validation: the CRYSTAL primary service must be present (case-insensitive). */
    fun hasCrystalService(serviceUuids: Iterable<String>): Boolean =
        serviceUuids.any { it.equals(CrystalGATT.SERVICE_UUID, ignoreCase = true) }

    /** Returns required characteristics missing from the discovered service. */
    fun missingRequiredCharacteristics(
        discoveredUuids: Iterable<String>,
    ): List<CrystalGATT.Characteristic> {
        val normalized = discoveredUuids.mapTo(mutableSetOf()) { it.lowercase(Locale.ROOT) }
        return CrystalGATT.REQUIRED_CHARACTERISTICS.filter { it.uuid !in normalized }
    }
}
