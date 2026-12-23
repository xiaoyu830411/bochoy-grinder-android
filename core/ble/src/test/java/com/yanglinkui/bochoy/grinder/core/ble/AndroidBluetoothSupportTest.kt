package com.yanglinkui.bochoy.grinder.core.ble

import android.bluetooth.BluetoothGattCharacteristic
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidBluetoothSupportTest {

    @Test
    fun `discovered grinder exposes Bluetooth MAC address as transport identity`() {
        val grinder = DiscoveredGrinder("02:00:00:00:0A:12", "CRYSTAL-A12", -42)
        assertEquals("02:00:00:00:0A:12", grinder.transportAddress)
        assertEquals("02:00:00:00:0A:12", grinder.id)
        assertEquals("CRYSTAL-A12", grinder.name)
        assertEquals(-42, grinder.rssi)
    }

    @Test
    fun `scan permissions use location before Android 12 and scan plus connect from API 31`() {
        assertEquals(setOf("android.permission.ACCESS_FINE_LOCATION"), AndroidBluetoothPermissions.scanPermissions(26))
        assertEquals(setOf("android.permission.ACCESS_FINE_LOCATION"), AndroidBluetoothPermissions.scanPermissions(30))
        assertEquals(
            setOf("android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"),
            AndroidBluetoothPermissions.scanPermissions(31),
        )
        assertEquals(
            setOf("android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"),
            AndroidBluetoothPermissions.scanPermissions(36),
        )
    }

    @Test
    fun `connect permissions require BLUETOOTH_CONNECT only on API 31 and above`() {
        assertTrue(AndroidBluetoothPermissions.connectPermissions(26).isEmpty())
        assertTrue(AndroidBluetoothPermissions.connectPermissions(30).isEmpty())
        assertEquals(setOf("android.permission.BLUETOOTH_CONNECT"), AndroidBluetoothPermissions.connectPermissions(31))
        assertEquals(setOf("android.permission.BLUETOOTH_CONNECT"), AndroidBluetoothPermissions.connectPermissions(36))
    }

    @Test
    fun `scan filter prefers advertisement or scan-response name and falls back to cached device name`() {
        assertEquals(
            "CRYSTAL-ADV",
            AndroidScanFilter.matchCrystalName("CRYSTAL-ADV", "CRYSTAL-CACHED"),
        )
        assertEquals(
            "CRYSTAL-CACHED",
            AndroidScanFilter.matchCrystalName(null, "CRYSTAL-CACHED"),
        )
        assertNull(AndroidScanFilter.matchCrystalName("OTHER-001", "CRYSTAL-CACHED"))
        assertNull(AndroidScanFilter.matchCrystalName(null, null))
        assertNull(AndroidScanFilter.matchCrystalName("crystal-lower", null))
    }

    @Test
    fun `scan filter normalizes MAC addresses to trimmed uppercase for deduplication`() {
        assertEquals("02:00:00:00:0A:12", AndroidScanFilter.normalizeAddress(" 02:00:00:00:0a:12 "))
        assertEquals(
            AndroidScanFilter.normalizeAddress("02:00:00:00:0a:12"),
            AndroidScanFilter.normalizeAddress("02:00:00:00:0A:12"),
        )
    }

    @Test
    fun `API 33 boundary selects value-based GATT overloads`() {
        assertFalse(AndroidGattApi.isApi33OrAbove(26))
        assertFalse(AndroidGattApi.isApi33OrAbove(32))
        assertTrue(AndroidGattApi.isApi33OrAbove(33))
        assertTrue(AndroidGattApi.isApi33OrAbove(36))
    }

    @Test
    fun `status and synchronous result codes treat only zero as success`() {
        assertTrue(AndroidGattApi.isGattSuccess(0))
        assertFalse(AndroidGattApi.isGattSuccess(133))
        assertTrue(AndroidGattApi.isCallAccepted(0))
        assertFalse(AndroidGattApi.isCallAccepted(201))
    }

    @Test
    fun `CCC payload selects notification indication disable or rejects unsupported characteristics`() {
        assertArrayEquals(
            byteArrayOf(0x01, 0x00),
            AndroidGattApi.cccPayload(BluetoothGattCharacteristic.PROPERTY_NOTIFY, enabled = true),
        )
        assertArrayEquals(
            byteArrayOf(0x02, 0x00),
            AndroidGattApi.cccPayload(BluetoothGattCharacteristic.PROPERTY_INDICATE, enabled = true),
        )
        assertArrayEquals(
            byteArrayOf(0x00, 0x00),
            AndroidGattApi.cccPayload(BluetoothGattCharacteristic.PROPERTY_READ, enabled = false),
        )
        assertNull(AndroidGattApi.cccPayload(BluetoothGattCharacteristic.PROPERTY_READ, enabled = true))
    }
}
