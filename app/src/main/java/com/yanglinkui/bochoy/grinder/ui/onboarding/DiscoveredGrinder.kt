package com.yanglinkui.bochoy.grinder.ui.onboarding

import androidx.annotation.StringRes
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Grinder

/**
 * UI discovery model for a nearby CRYSTAL grinder advertisement.
 *
 * Identity is [transportAddress] (BLE MAC / stable transport identifier), never the broadcast
 * name (`CRYSTAL-XXXX`), which is only a discovery hint and not authentication (PROTOCOL.md §2).
 */
data class DiscoveredGrinder(
    val transportAddress: String,
    val name: String,
    val rssi: Int,
) {
    val id: String get() = transportAddress

    val signalStrength: GrinderSignalStrength
        get() = GrinderSignalStrength.fromRssi(rssi)
}

enum class GrinderSignalStrength(
    @StringRes val labelRes: Int,
) {
    Strong(R.string.onboarding_signal_strong),
    Good(R.string.onboarding_signal_good),
    ;

    companion object {
        /** Matches frozen iOS OnboardingView: `rssi >= -55` is strong, otherwise good. */
        fun fromRssi(rssi: Int): GrinderSignalStrength =
            if (rssi >= -55) Strong else Good
    }
}

fun Grinder.toDiscoveredGrinder(rssi: Int = -50): DiscoveredGrinder =
    DiscoveredGrinder(transportAddress = transportAddress, name = name, rssi = rssi)
