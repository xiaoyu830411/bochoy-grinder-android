package com.yanglinkui.bochoy.grinder.ui

import com.yanglinkui.bochoy.grinder.core.ble.GrinderSystemState
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.session.MultiStepRunState
import com.yanglinkui.bochoy.grinder.ui.profiles.MultiStepProgressUi
import com.yanglinkui.bochoy.grinder.ui.profiles.ProfileSessionUiState
import com.yanglinkui.bochoy.grinder.ui.profiles.ReadyPhase
import com.yanglinkui.bochoy.grinder.ui.profiles.ReadyStepUi
import com.yanglinkui.bochoy.grinder.ui.profiles.ReadySystemState
import com.yanglinkui.bochoy.grinder.ui.session.sessionFailureMessageRes
import com.yanglinkui.bochoy.grinder.ui.session.shouldShowSessionCover

/** One mapping shared by the embedded Ready route and the full-screen session cover. */
internal fun GrindSessionCoordinator.toProfileSessionUiState(
    state: GrindSessionCoordinator.State,
    appControlDisabled: Boolean,
): ProfileSessionUiState {
    val run = state.multiStepRun
    return ProfileSessionUiState(
        phase = when (state.phase) {
            GrindSessionCoordinator.Phase.Idle -> ReadyPhase.Idle
            GrindSessionCoordinator.Phase.AwaitingSync -> ReadyPhase.AwaitingSync
            GrindSessionCoordinator.Phase.Sending -> ReadyPhase.Sending
            is GrindSessionCoordinator.Phase.ReadyToStart -> ReadyPhase.ReadyToStart
            GrindSessionCoordinator.Phase.Starting -> ReadyPhase.Starting
            is GrindSessionCoordinator.Phase.Grinding -> ReadyPhase.Grinding
            GrindSessionCoordinator.Phase.CompletedWithoutRecord -> ReadyPhase.CompletedWithoutRecord
            is GrindSessionCoordinator.Phase.Failure -> ReadyPhase.Failure
        },
        isConnected = state.isConnected,
        systemState = when (state.systemState) {
            GrinderSystemState.Idle -> ReadySystemState.Idle
            GrinderSystemState.Grinding -> ReadySystemState.Grinding
            is GrinderSystemState.Unknown, null -> ReadySystemState.Unknown
        },
        isParameterAdjusting = isParameterAdjusting,
        hasVerifiedParameters = hasVerifiedParameters,
        parametersAlreadyInPlace = state.parametersAlreadyInPlace,
        isAppControlDisabled = appControlDisabled,
        isPhysicalSessionActive = isPhysicalSessionActive,
        grinderName = deviceName.orEmpty(),
        pushedParameters = state.pushedParameters?.let {
            GrindParameters(it.grind, it.motor, it.feed)
        },
        currentPreparedStep = currentPreparedStep?.let(::ReadyStepUi),
        multiStepRun = run?.let {
            MultiStepProgressUi(
                currentStepIndex = it.currentStepIndex,
                totalSteps = it.plan.steps.size,
                hasStarted = it.hasStarted,
                nextSyncAtMillis = (it.transition as? MultiStepRunState.Transition.Waiting)
                    ?.nextSyncAtMillis,
                awaitingContinuation = it.transition is MultiStepRunState.Transition.AwaitingContinuation,
            )
        },
        failureMessageRes = (state.phase as? GrindSessionCoordinator.Phase.Failure)
            ?.error
            ?.let(::sessionFailureMessageRes),
        startErrorRes = state.startError?.let(::sessionFailureMessageRes),
    )
}

internal fun shouldShowRootSessionLayer(state: GrindSessionCoordinator.State): Boolean =
    shouldShowSessionCover(state) || state.phase == GrindSessionCoordinator.Phase.Starting

internal fun shouldMoveSessionToBackground(state: GrindSessionCoordinator.State): Boolean =
    state.phase == GrindSessionCoordinator.Phase.Starting ||
        state.phase is GrindSessionCoordinator.Phase.Grinding

internal fun shouldHandleBeansProfileBack(
    sessionState: GrindSessionCoordinator.State?,
    preparationBackAction: GrindSessionCoordinator.PreparationBackAction?,
): Boolean = sessionState?.let(::shouldShowRootSessionLayer) != true &&
    (preparationBackAction == null ||
        preparationBackAction == GrindSessionCoordinator.PreparationBackAction.Hidden)
