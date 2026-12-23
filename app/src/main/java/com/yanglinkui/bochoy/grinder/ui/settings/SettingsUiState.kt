package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.annotation.StringRes
import com.yanglinkui.bochoy.grinder.BuildConfig
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.GrinderRules
import com.yanglinkui.bochoy.grinder.ui.onboarding.DiscoveredGrinder
import java.util.UUID

/** Connection status of a registered grinder, owned by app/BLE orchestration. */
enum class GrinderConnectionStatus {
    Disconnected,
    Connecting,
    Connected,
}

@StringRes
fun GrinderConnectionStatus.labelRes(): Int = when (this) {
    GrinderConnectionStatus.Disconnected -> R.string.state_not_connected
    GrinderConnectionStatus.Connecting -> R.string.state_connecting
    GrinderConnectionStatus.Connected -> R.string.state_connected
}

/** Optional Bluetooth runtime permission / radio status supplied by the parent. */
data class BluetoothPermissionUiState(
    val hasRequiredPermissions: Boolean = true,
    val isBluetoothEnabled: Boolean = true,
    val isPermanentlyDenied: Boolean = false,
) {
    val needsAttention: Boolean
        get() = !hasRequiredPermissions || !isBluetoothEnabled
}

enum class SettingsError(@StringRes val messageRes: Int) {
    BluetoothUnavailable(R.string.error_bluetooth),
    ConnectionFailed(R.string.error_connect),
}

/**
 * Immutable UI state for [SettingsTab].
 *
 * All BLE and persistence effects are delegated to callbacks; this state never holds Android BLE
 * objects and never triggers motor start.
 */
data class SettingsUiState(
    val grinders: List<Grinder> = emptyList(),
    val profileCountsByGrinderId: Map<UUID, Int> = emptyMap(),
    val preferences: PreferencesSnapshot = PreferencesSnapshot(),
    val discoveredGrinders: List<DiscoveredGrinder> = emptyList(),
    val isScanning: Boolean = false,
    val connectionStates: Map<UUID, GrinderConnectionStatus> = emptyMap(),
    val permissionState: BluetoothPermissionUiState = BluetoothPermissionUiState(),
    val isDemoMode: Boolean = false,
    val appVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
    val error: SettingsError? = null,
)

object SettingsPresentation {
    /** Frozen iOS sorts paired grinders by creation time; the persisted flag selects Default. */
    fun sortedGrinders(grinders: List<Grinder>): List<Grinder> =
        grinders.sortedBy { it.createdAt }

    fun connectionStatus(
        grinderId: UUID,
        connectionStates: Map<UUID, GrinderConnectionStatus>,
    ): GrinderConnectionStatus =
        connectionStates[grinderId] ?: GrinderConnectionStatus.Disconnected

    /** A discovered row is disabled in the pairing sheet once its address is connected/connecting. */
    fun isDiscoveredDeviceUnavailable(
        device: DiscoveredGrinder,
        grinders: List<Grinder>,
        connectionStates: Map<UUID, GrinderConnectionStatus>,
    ): Boolean {
        val paired = grinders.firstOrNull { it.transportAddress == device.transportAddress }
            ?: return false
        return connectionStatus(paired.id, connectionStates) != GrinderConnectionStatus.Disconnected
    }

    fun canSaveRename(draft: String): Boolean = draft.trim().isNotEmpty()

    fun limitRenameInput(raw: String): String = GrinderRules.limitNameInput(raw)

    fun normalizedRenameOrNull(draft: String): String? =
        runCatching { GrinderRules.normalizeName(draft) }.getOrNull()
}
