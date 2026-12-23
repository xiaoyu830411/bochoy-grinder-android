package com.yanglinkui.bochoy.grinder.ui.safety

import androidx.annotation.StringRes
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences

/**
 * Ordered safety points shared by the first-run safety gate and the Settings review sheet.
 * Mirrors frozen iOS `SafetyUseView` / `SafetyUseContentView` (ADR 0010).
 *
 * Note: BLE STOP (`BOOT_SIGN=4`) is never presented as an emergency stop or person-safety
 * boundary; the copy directs users to the grinder's own stop/power controls.
 */
enum class SafetyPointKind(
    @StringRes val titleRes: Int,
    @StringRes val detailRes: Int,
) {
    Monitor(R.string.safety_monitor_title, R.string.safety_monitor_body),
    Bluetooth(R.string.safety_bluetooth_title, R.string.safety_bluetooth_body),
    Stop(R.string.safety_stop_title, R.string.safety_stop_body),
    Manual(R.string.safety_manual_title, R.string.safety_manual_body),
}

object SafetyPresentation {
    @StringRes
    val compatibilityRes: Int = R.string.safety_compatibility

    val orderedPoints: List<SafetyPointKind> = SafetyPointKind.entries

    /**
     * Pure version gate. Real mode must acknowledge [currentVersion] before BLE is initialized;
     * demo mode never auto-presents the reminder. Settings review does not require acknowledgment.
     */
    fun shouldRequireAcknowledgment(
        isRealMode: Boolean,
        acknowledgedVersion: Int,
        currentVersion: Int = AppPreferences.CURRENT_SAFETY_VERSION,
    ): Boolean = isRealMode && acknowledgedVersion < currentVersion
}
