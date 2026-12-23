package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.flow.Flow

/**
 * One raw GATT notification (PROTOCOL.md §6). Length validation belongs to the consumer (§6.3).
 */
data class GATTNotification(
    val characteristic: Characteristic,
    val data: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is GATTNotification && characteristic == other.characteristic && data.contentEquals(other.data)

    override fun hashCode(): Int = 31 * characteristic.hashCode() + data.contentHashCode()
}

/**
 * Transport abstraction for a single grinder connection.
 *
 * Implementations:
 * - [AndroidGattTransport]: native BluetoothLeScanner / BluetoothGatt for API 26..36.
 * - [FakeGattTransport]: scriptable in-memory transport for unit, session, and UI tests.
 *
 * All reads and writes with response must fail within 5 seconds rather than suspending forever.
 */
interface GATTTransport {

    /**
     * Hot stream of raw characteristic notifications. Completes when the underlying connection is
     * closed or reset; notifications arriving after disconnect must not be published.
     */
    val notifications: Flow<GATTNotification>

    /** GATT Write With Response. Completion proves only the ATT write, never motor/servo action. */
    suspend fun writeWithResponse(data: ByteArray, to: Characteristic)

    /** GATT Read. Returns raw bytes; consumers must validate exact 2-byte length. */
    suspend fun read(characteristic: Characteristic): ByteArray

    /** Enables/disables notifications (including writing the 0x2902 CCC descriptor on Android). */
    suspend fun setNotify(enabled: Boolean, forCharacteristic: Characteristic)
}
