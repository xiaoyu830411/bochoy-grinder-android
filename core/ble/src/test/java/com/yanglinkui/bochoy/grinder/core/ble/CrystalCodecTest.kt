package com.yanglinkui.bochoy.grinder.core.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** PROTOCOL.md §4 and §13 protocol vectors: fixed 2-byte big-endian UInt16 codec. */
class CrystalCodecTest {

    @Test
    fun `protocol section 13 vectors encode to exact big-endian bytes`() {
        val vectors = listOf(
            3 to byteArrayOf(0x00.toByte(), 0x03.toByte()),
            4 to byteArrayOf(0x00.toByte(), 0x04.toByte()),
            5 to byteArrayOf(0x00.toByte(), 0x05.toByte()),
            830 to byteArrayOf(0x03.toByte(), 0x3E.toByte()),
            1200 to byteArrayOf(0x04.toByte(), 0xB0.toByte()),
            88 to byteArrayOf(0x00.toByte(), 0x58.toByte()),
            1500 to byteArrayOf(0x05.toByte(), 0xDC.toByte()),
            0 to byteArrayOf(0x00.toByte(), 0x00.toByte()),
            1 to byteArrayOf(0x00.toByte(), 0x01.toByte()),
            150 to byteArrayOf(0x00.toByte(), 0x96.toByte()),
            65535 to byteArrayOf(0xFF.toByte(), 0xFF.toByte()),
        )
        for ((value, expected) in vectors) {
            assertArrayEquals("encode($value)", expected, CrystalCodec.encode(value))
            assertEquals("decode(${expected.contentToString()})", value, CrystalCodec.decode(expected))
        }
    }

    @Test
    fun `decode little-endian trap yields 15875 rather than 830`() {
        assertEquals(15875, CrystalCodec.decode(byteArrayOf(0x3E, 0x03)))
    }

    @Test
    fun `decode rejects ASCII base64 and decimal string bytes`() {
        assertNull(CrystalCodec.decode("Az4=".toByteArray(Charsets.US_ASCII)))
        assertNull(CrystalCodec.decode("830".toByteArray(Charsets.US_ASCII)))
        assertNull(CrystalCodec.decode("Bdw=".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun `decode rejects wrong length instead of treating as zero`() {
        assertNull(CrystalCodec.decode(byteArrayOf()))
        assertNull(CrystalCodec.decode(byteArrayOf(0x00)))
        assertNull(CrystalCodec.decode(byteArrayOf(0x01)))
        assertNull(CrystalCodec.decode(byteArrayOf(0x00, 0x00, 0x00)))
        assertNull(CrystalCodec.decode(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
    }

    @Test
    fun `encode rejects values outside uint16 range`() {
        assertThrows(IllegalArgumentException::class.java) { CrystalCodec.encode(-1) }
        assertThrows(IllegalArgumentException::class.java) { CrystalCodec.encode(65536) }
        assertThrows(IllegalArgumentException::class.java) { CrystalCodec.encode(Int.MAX_VALUE) }
    }

    @Test
    fun `decodeOrThrow rejects wrong length`() {
        assertEquals(830, CrystalCodec.decodeOrThrow(byteArrayOf(0x03, 0x3E)))
        assertThrows(IllegalArgumentException::class.java) {
            CrystalCodec.decodeOrThrow(byteArrayOf(0x03))
        }
    }

    @Test
    fun `round trip covers boundary and sampled uint16 values`() {
        val samples = listOf(0, 1, 2, 5, 10, 88, 150, 151, 830, 1200, 1500, 1501, 32767, 32768, 65534, 65535)
        for (value in samples) {
            assertEquals(value, CrystalCodec.decode(CrystalCodec.encode(value)))
        }
        for (value in 0..65535 step 257) {
            val encoded = CrystalCodec.encode(value)
            assertEquals(2, encoded.size)
            assertEquals(value, CrystalCodec.decode(encoded))
        }
    }
}
