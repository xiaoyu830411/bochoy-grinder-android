package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.annotation.StringRes
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Drink

/**
 * Immutable session / preparation state supplied by the parent orchestrator (e.g. AppModel).
 * UI never instantiates BLE transports or starts motors on its own.
 */
enum class ReadyPhase {
    Idle,
    Syncing,
    AwaitingSync,
    Sending,
    ReadyToStart,
    Starting,
    Grinding,
    CompletedWithoutRecord,
    Failure,
}

enum class ReadySystemState {
    Unknown,
    Idle,
    Grinding,
}

enum class ReadyBackAction {
    Hidden,
    CancelPreparation,
    AbandonRemaining,
}

data class ReadyStepUi(
    val grind: Int,
    val motor: Int,
    val feed: Int,
    val doseGrams: Double?,
) {
    constructor(step: GrindStep) : this(step.grind, step.motor, step.feed, step.doseGrams)
}

data class MultiStepProgressUi(
    val currentStepIndex: Int,
    val totalSteps: Int,
    val hasStarted: Boolean = false,
    val nextSyncAtMillis: Long? = null,
    val awaitingContinuation: Boolean = false,
)

data class ProfileSessionUiState(
    val phase: ReadyPhase = ReadyPhase.Idle,
    val isConnected: Boolean = false,
    val systemState: ReadySystemState = ReadySystemState.Unknown,
    val isParameterAdjusting: Boolean = false,
    val hasVerifiedParameters: Boolean = false,
    val parametersAlreadyInPlace: Boolean = false,
    val isAppControlDisabled: Boolean = false,
    val isPhysicalSessionActive: Boolean = false,
    val grinderName: String = "",
    val pushedParameters: GrindParameters? = null,
    val currentPreparedStep: ReadyStepUi? = null,
    val multiStepRun: MultiStepProgressUi? = null,
    @StringRes val failureMessageRes: Int? = null,
    val failureMessage: String? = null,
    @StringRes val startErrorRes: Int? = null,
    val startError: String? = null,
) {
    val isSending: Boolean
        get() = phase == ReadyPhase.Sending || phase == ReadyPhase.Syncing || phase == ReadyPhase.AwaitingSync

    val isStarting: Boolean get() = phase == ReadyPhase.Starting

    val hasFailure: Boolean
        get() = phase == ReadyPhase.Failure &&
            (failureMessageRes != null || failureMessage != null) &&
            !(isPhysicalSessionActive &&
                (failureMessageRes == R.string.ready_resync_required ||
                    failureMessage == "ready.resyncRequired"))

    val isReadyForStart: Boolean
        get() = phase == ReadyPhase.ReadyToStart &&
            (!isConnected || systemState == ReadySystemState.Idle) &&
            hasVerifiedParameters &&
            !isParameterAdjusting

    val showsReadyContent: Boolean get() = isStarting || isReadyForStart

    val backAction: ReadyBackAction
        get() = when {
            multiStepRun?.hasStarted == true -> ReadyBackAction.AbandonRemaining
            phase == ReadyPhase.Idle || phase == ReadyPhase.CompletedWithoutRecord -> ReadyBackAction.Hidden
            isPhysicalSessionActive -> ReadyBackAction.Hidden
            else -> ReadyBackAction.CancelPreparation
        }

    val isPreparationActive: Boolean
        get() = phase == ReadyPhase.AwaitingSync ||
            phase == ReadyPhase.Sending ||
            phase == ReadyPhase.ReadyToStart ||
            phase == ReadyPhase.Starting ||
            phase == ReadyPhase.Failure ||
            multiStepRun?.awaitingContinuation == true ||
            multiStepRun?.nextSyncAtMillis != null

    companion object {
        val Disconnected = ProfileSessionUiState()
    }
}

/** Callbacks from profile UI to the parent's session coordinator. None of these auto-start a motor. */
data class ProfileSessionCallbacks(
    val onSelectProfile: (profile: GrindProfile, drink: Drink) -> Unit = { _, _ -> },
    val onPrepare: (GrindStepPlan) -> Unit = {},
    val onStart: () -> Unit = {},
    val onCancelPreparation: () -> Unit = {},
    val onRetryPreparation: () -> Unit = {},
    val onRecheckParameters: () -> Unit = {},
    val onAbandonRemaining: () -> Unit = {},
    val onAcknowledgeStartError: () -> Unit = {},
    val onCompletedWithoutRecord: () -> Unit = {},
)

fun defaultFailureRes(message: String?): Int? = when (message) {
    "grinder.busy" -> R.string.grinder_busy
    "ready.resyncRequired" -> R.string.ready_resync_required
    else -> null
}
