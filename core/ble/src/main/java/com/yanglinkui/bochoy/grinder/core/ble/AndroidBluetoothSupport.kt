package com.yanglinkui.bochoy.grinder.core.ble

import android.Manifest
import android.bluetooth.BluetoothGattCharacteristic
import android.os.Build
import java.util.Locale

/**
 * A nearby CRYSTAL grinder discovered during scanning (PROTOCOL.md §2).
 *
 * Identity is [transportAddress] (the Bluetooth MAC address), never the broadcast name
 * (`CRYSTAL-XXXX`), which is only a discovery hint and not device authentication.
 */
data class DiscoveredGrinder(
    val transportAddress: String,
    val name: String,
    val rssi: Int,
) {
    val id: String get() = transportAddress
}

/** Connection phase of [AndroidGattTransport], suitable for app-level 10 s connect / 30 s retry windows. */
enum class ConnectionState {
    IDLE,
    CONNECTING,
    DISCOVERING_SERVICES,
    CONNECTED,
    DISCONNECTED,
}

/** Runtime permission requirements by SDK level (API 26..36). Install-time permissions are omitted. */
internal object AndroidBluetoothPermissions {

    fun scanPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Set<String> =
        if (sdkInt >= Build.VERSION_CODES.S) {
            setOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            setOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun connectPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Set<String> =
        if (sdkInt >= Build.VERSION_CODES.S) {
            setOf(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            emptySet()
        }
}

/** Pure scan name resolution, prefix matching, and address normalization (JVM-testable). */
internal object AndroidScanFilter {

    fun normalizeAddress(address: String): String = address.trim().uppercase(Locale.ROOT)

    /** Advertisement / scan-response name takes precedence over the framework's cached device name. */
    fun resolveName(scanRecordName: String?, cachedDeviceName: String?): String? =
        scanRecordName ?: cachedDeviceName

    /** Returns the matched local name if it carries the `CRYSTAL-` prefix, otherwise `null`. */
    fun matchCrystalName(scanRecordName: String?, cachedDeviceName: String?): String? {
        val name = resolveName(scanRecordName, cachedDeviceName)
        return if (CrystalDiscovery.isCrystalDevice(name)) name else null
    }
}

/** Pure SDK-gating, status-code, and CCC descriptor payload decisions (JVM-testable). */
internal object AndroidGattApi {

    const val SDK_WITH_VALUE_CALLBACKS: Int = 33

    fun isApi33OrAbove(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        sdkInt >= SDK_WITH_VALUE_CALLBACKS

    fun isGattSuccess(status: Int): Boolean = status == 0

    /** API 33+ `BluetoothStatusCodes.SUCCESS` is 0; non-zero codes indicate synchronous rejection. */
    fun isCallAccepted(resultCode: Int): Boolean = resultCode == 0

    /**
     * CCC descriptor payload for [enabled] given [properties] bitmask:
     * - `null` if notifications/indications are unsupported while enabling.
     * - `01 00` for Notify, `02 00` for Indicate-only, `00 00` for disable.
     */
    fun cccPayload(properties: Int, enabled: Boolean): ByteArray? {
        if (!enabled) return byteArrayOf(0x00, 0x00)
        val supportsNotify = properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
        val supportsIndicate = properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0
        return when {
            supportsNotify -> byteArrayOf(0x01, 0x00)
            supportsIndicate -> byteArrayOf(0x02, 0x00)
            else -> null
        }
    }
}
