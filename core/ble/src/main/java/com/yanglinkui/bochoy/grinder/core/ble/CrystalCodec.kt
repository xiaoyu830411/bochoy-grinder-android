package com.yanglinkui.bochoy.grinder.core.ble

/**
 * CRYSTAL BLE protocol codec: every GATT value is a fixed 2-byte big-endian unsigned 16-bit integer.
 *
 * Kotlin [Int] represents the protocol's `uint16` (range `0..65535`). Wrong-length payloads are
 * rejected as `null` / [IllegalArgumentException] and are never treated as zero (PROTOCOL.md §4, §6.3).
 */
object CrystalCodec {

    /** Encodes a `uint16` ([0, 65535]) as exactly two bytes, high byte first. */
    fun encode(value: Int): ByteArray {
        require(value in 0..0xFFFF) { "UInt16 value out of range: $value" }
        return byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())
    }

    /** Decodes a 2-byte big-endian `uint16`, or returns `null` when [data] is not exactly 2 bytes. */
    fun decode(data: ByteArray): Int? {
        if (data.size != 2) return null
        return ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
    }

    /** Decodes a 2-byte big-endian `uint16`, throwing [IllegalArgumentException] on wrong length. */
    fun decodeOrThrow(data: ByteArray): Int =
        decode(data) ?: throw IllegalArgumentException("Expected 2-byte UInt16, got ${data.size} bytes")
}
