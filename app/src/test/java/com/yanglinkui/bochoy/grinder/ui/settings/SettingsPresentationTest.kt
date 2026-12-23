package com.yanglinkui.bochoy.grinder.ui.settings

import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.onboarding.DiscoveredGrinder
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPresentationTest {

    private val first = Grinder(
        id = UUID.fromString("00000000-0000-0000-0000-000000000001"),
        transportAddress = "02:00:00:00:00:01",
        name = "吧台磨",
        createdAt = 100L,
    )
    private val second = Grinder(
        id = UUID.fromString("00000000-0000-0000-0000-000000000002"),
        transportAddress = "02:00:00:00:00:02",
        name = "手冲磨",
        createdAt = 200L,
    )

    @Test
    fun `sortedGrinders orders by createdAt ascending`() {
        val sorted = SettingsPresentation.sortedGrinders(listOf(second, first))
        assertEquals(listOf(first, second), sorted)
    }

    @Test
    fun `connectionStatus defaults to Disconnected when absent`() {
        assertEquals(
            GrinderConnectionStatus.Disconnected,
            SettingsPresentation.connectionStatus(first.id, emptyMap()),
        )
        assertEquals(
            GrinderConnectionStatus.Connected,
            SettingsPresentation.connectionStatus(
                first.id,
                mapOf(first.id to GrinderConnectionStatus.Connected),
            ),
        )
    }

    @Test
    fun `discovered device is unavailable only when paired and connected or connecting`() {
        val advertisement = DiscoveredGrinder(first.transportAddress, "CRYSTAL-0001", -45)
        val unknown = DiscoveredGrinder("02:00:00:00:99:99", "CRYSTAL-9999", -50)

        assertFalse(
            SettingsPresentation.isDiscoveredDeviceUnavailable(advertisement, emptyList(), emptyMap()),
        )
        assertFalse(
            SettingsPresentation.isDiscoveredDeviceUnavailable(unknown, listOf(first), emptyMap()),
        )
        assertFalse(
            SettingsPresentation.isDiscoveredDeviceUnavailable(
                advertisement,
                listOf(first),
                mapOf(first.id to GrinderConnectionStatus.Disconnected),
            ),
        )
        assertTrue(
            SettingsPresentation.isDiscoveredDeviceUnavailable(
                advertisement,
                listOf(first),
                mapOf(first.id to GrinderConnectionStatus.Connecting),
            ),
        )
        assertTrue(
            SettingsPresentation.isDiscoveredDeviceUnavailable(
                advertisement,
                listOf(first),
                mapOf(first.id to GrinderConnectionStatus.Connected),
            ),
        )
    }

    @Test
    fun `rename validation trims whitespace and enforces twenty code points`() {
        assertTrue(SettingsPresentation.canSaveRename("  新吧台磨  "))
        assertFalse(SettingsPresentation.canSaveRename(" \n\t "))
        assertEquals("新吧台磨", SettingsPresentation.normalizedRenameOrNull("  新吧台磨  "))
        assertNull(SettingsPresentation.normalizedRenameOrNull("   "))
        assertNull(SettingsPresentation.normalizedRenameOrNull("磨".repeat(21)))

        val limited = SettingsPresentation.limitRenameInput("磨".repeat(21))
        assertEquals("磨".repeat(20), limited)
    }

    @Test
    fun `default identity is persisted independently of creation order`() {
        val defaultSecond = second.copy(isDefault = true)
        val sorted = SettingsPresentation.sortedGrinders(listOf(defaultSecond, first))

        assertEquals(first, sorted.first())
        assertFalse(sorted.first().isDefault)
        assertEquals(defaultSecond, sorted.last())
        assertTrue(sorted.last().isDefault)
    }

    @Test
    fun `permission status flags missing permissions or disabled bluetooth`() {
        assertFalse(BluetoothPermissionUiState().needsAttention)
        assertTrue(BluetoothPermissionUiState(hasRequiredPermissions = false).needsAttention)
        assertTrue(BluetoothPermissionUiState(isBluetoothEnabled = false).needsAttention)
    }
}
