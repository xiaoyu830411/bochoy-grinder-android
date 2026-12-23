package com.yanglinkui.bochoy.grinder.ui.onboarding

import com.yanglinkui.bochoy.grinder.domain.GrinderRules

/**
 * Immutable first-pairing wizard state (frozen iOS `OnboardingFlowState`).
 *
 * - Name is capped at [GrinderRules.MAX_NAME_LENGTH] Unicode code points (surrogate-safe).
 * - Rescanning clears device selection and pairing error, but preserves the edited name draft.
 * - Selecting another device clears any prior pairing error.
 */
data class OnboardingUiState(
    val selectedTransportAddress: String? = null,
    val name: String = "",
    val isPairing: Boolean = false,
    val showsPairingError: Boolean = false,
    val isScanSettling: Boolean = true,
) {
    constructor(defaultName: String) : this(name = GrinderRules.limitNameInput(defaultName))

    val trimmedName: String get() = name.trim()

    val canPair: Boolean
        get() = selectedTransportAddress != null && trimmedName.isNotEmpty() && !isPairing

    val isDeviceInteractionLocked: Boolean
        get() = isScanSettling || isPairing

    fun select(transportAddress: String): OnboardingUiState =
        if (isPairing) {
            this
        } else {
            copy(selectedTransportAddress = transportAddress, showsPairingError = false)
        }

    fun clearSelection(): OnboardingUiState =
        if (isPairing) {
            this
        } else {
            copy(selectedTransportAddress = null, showsPairingError = false)
        }

    fun updateName(raw: String): OnboardingUiState =
        copy(name = GrinderRules.limitNameInput(raw))

    fun scanSettled(): OnboardingUiState =
        copy(isScanSettling = false)

    fun rescanStarted(): OnboardingUiState =
        copy(
            selectedTransportAddress = null,
            showsPairingError = false,
            isScanSettling = true,
        )

    fun pairStarted(): OnboardingUiState =
        if (!canPair) {
            this
        } else {
            copy(isPairing = true, showsPairingError = false)
        }

    fun pairFinished(success: Boolean): OnboardingUiState =
        copy(isPairing = false, showsPairingError = !success)

    fun selectedDevice(discovered: List<DiscoveredGrinder>): DiscoveredGrinder? =
        discovered.firstOrNull { it.transportAddress == selectedTransportAddress }
}
