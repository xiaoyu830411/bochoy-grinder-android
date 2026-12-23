package com.yanglinkui.bochoy.grinder.ui.session

import androidx.annotation.StringRes
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.core.ble.GrinderSystemState
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.session.MultiStepRunState
import java.math.BigDecimal
import java.time.Instant

/** Three device-native integer scales actually sent to the grinder. */
data class ParameterTriplet(
    val grind: Int,
    val motor: Int,
    val feed: Int,
)

/** 1-based step progress (`Segment x of y`). */
data class StepProgress(
    val current: Int,
    val total: Int,
)

data class PreparationHeading(
    @StringRes val textRes: Int,
    val stepNumber: Int? = null,
)

data class DeviceStatusPresentation(
    @StringRes val textRes: Int,
    val tone: Tone,
) {
    enum class Tone { Muted, Accent, Danger }
}

/** Pure screen model for the unified preparation / grinding / completion flow. */
sealed interface SessionScreenModel {
    data object Empty : SessionScreenModel

    data class Preparation(
        val drinkName: String,
        val profileName: String,
        val beanNames: List<String>,
        val grinderName: String,
        val currentStep: GrindStep?,
        val pushedParameters: ParameterTriplet?,
        val stepProgress: StepProgress?,
        val showDoNotQuit: Boolean,
        val heading: PreparationHeading,
        @StringRes val hintRes: Int?,
        val nextSyncAtMillis: Long?,
        val deviceStatus: DeviceStatusPresentation,
        val isReadyForStart: Boolean,
        val hasVerifiedParameters: Boolean,
        val hasFailure: Boolean,
        val isConnected: Boolean,
        val showUnknownSystemState: Boolean,
        val awaitingContinuation: Boolean,
        val canContinue: Boolean,
        val canResync: Boolean,
        val showStartControls: Boolean,
        val showPhysicalStartPrompt: Boolean,
        val backAction: GrindSessionCoordinator.PreparationBackAction,
        val startError: GrindSessionCoordinator.SessionFailure?,
        val failure: GrindSessionCoordinator.SessionFailure? = null,
    ) : SessionScreenModel

    data class Grinding(
        val startedAt: Instant,
        val drinkName: String,
        val profileName: String,
        val beanNames: List<String>,
        val grinderName: String,
        val pushedParameters: ParameterTriplet?,
        val stepProgress: StepProgress?,
        val showDoNotQuit: Boolean,
        val canStopFromApp: Boolean,
        @StringRes val stopMessageRes: Int,
        val sessionResultError: GrindSessionCoordinator.SessionFailure? = null,
    ) : SessionScreenModel

    data class CompletedWithoutRecord(
        val isIncomplete: Boolean,
        val executedSteps: Int?,
        val plannedSteps: Int?,
    ) : SessionScreenModel
}

@StringRes
fun sessionFailureMessageRes(failure: GrindSessionCoordinator.SessionFailure): Int = when (failure) {
    GrindSessionCoordinator.SessionFailure.GrinderNotConnected -> R.string.grinder_not_connected
    GrindSessionCoordinator.SessionFailure.GrinderBusy -> R.string.grinder_busy
    GrindSessionCoordinator.SessionFailure.ReadyStatePending -> R.string.ready_state_pending
    GrindSessionCoordinator.SessionFailure.PushNotInPlace -> R.string.push_not_in_place
    GrindSessionCoordinator.SessionFailure.PushUnconfirmed -> R.string.push_unconfirmed
    GrindSessionCoordinator.SessionFailure.ReadyResyncRequired -> R.string.ready_resync_required
    GrindSessionCoordinator.SessionFailure.StartFailed -> R.string.start_failed
    GrindSessionCoordinator.SessionFailure.StartUnconfirmed -> R.string.start_unconfirmed
    GrindSessionCoordinator.SessionFailure.SessionUnconfirmed -> R.string.session_unconfirmed
}

/** Maps raw localization keys (e.g. from diagnostics or legacy bridges) to existing resources. */
@StringRes
fun sessionFailureMessageRes(rawKey: String?): Int? = when (rawKey) {
    "grinder.not.connected" -> R.string.grinder_not_connected
    "grinder.busy" -> R.string.grinder_busy
    "ready.statePending" -> R.string.ready_state_pending
    "push.not.in.place" -> R.string.push_not_in_place
    "push.unconfirmed" -> R.string.push_unconfirmed
    "ready.resyncRequired" -> R.string.ready_resync_required
    "start.failed" -> R.string.start_failed
    "start.unconfirmed" -> R.string.start_unconfirmed
    "session.unconfirmed" -> R.string.session_unconfirmed
    else -> null
}

/** iOS `RootTabView.showsSessionCover`: multi-step runs after first start, grinding, or no-record end. */
fun shouldShowSessionCover(state: GrindSessionCoordinator.State): Boolean =
    state.multiStepRun?.hasStarted == true ||
        state.phase is GrindSessionCoordinator.Phase.Grinding ||
        state.phase == GrindSessionCoordinator.Phase.CompletedWithoutRecord

/** Whether a preparation snapshot / phase should present the full-screen Ready page. */
fun shouldShowPreparation(state: GrindSessionCoordinator.State): Boolean {
    if (shouldShowSessionCover(state)) return false
    return state.phase is GrindSessionCoordinator.Phase.AwaitingSync ||
        state.phase is GrindSessionCoordinator.Phase.Sending ||
        state.phase is GrindSessionCoordinator.Phase.ReadyToStart ||
        state.phase == GrindSessionCoordinator.Phase.Starting ||
        state.phase is GrindSessionCoordinator.Phase.Failure ||
        state.pushedParameters != null ||
        state.preparedStep != null ||
        state.multiStepRun != null
}

fun resolveGrinderDisplayName(preferred: String?, fallback: String? = null): String =
    preferred?.takeIf { it.isNotBlank() }
        ?: fallback?.takeIf { it.isNotBlank() }
        ?: "CRYSTAL"

/** Formats per-step reference dose like iOS `%g g`; blank stays an em dash. */
fun formatReferenceDose(grams: Double?): String {
    if (grams == null || !grams.isFinite()) return "—"
    val normalized = BigDecimal.valueOf(grams).stripTrailingZeros().toPlainString()
    return "$normalized g"
}

/** `profile · bean1 · bean2`, omitting blank components (iOS `SessionView` subtitle). */
fun formatProfileAndBeans(profileName: String, beanNames: List<String>): String =
    listOf(profileName, beanNames.filter { it.isNotBlank() }.joinToString(" · "))
        .filter { it.isNotBlank() }
        .joinToString(" · ")

fun remainingSyncSeconds(nextSyncAtMillis: Long, nowMillis: Long): Int =
    ((nextSyncAtMillis - nowMillis).coerceAtLeast(0L) + 999L).div(1000L).toInt()

fun preparationHeading(
    currentStep: GrindStep?,
    stepIndex: Int,
    showsReadyContent: Boolean,
    isPhysicalSessionActive: Boolean,
    awaitingContinuation: Boolean,
    hasFailure: Boolean,
): PreparationHeading = when {
    awaitingContinuation -> PreparationHeading(R.string.multi_continue_heading)
    hasFailure -> PreparationHeading(R.string.ready_sync_failed_heading)
    isPhysicalSessionActive -> PreparationHeading(R.string.ready_physical_grinding)
    currentStep == null -> PreparationHeading(
        if (showsReadyContent) R.string.ready_heading else R.string.ready_syncing_heading,
    )
    else -> PreparationHeading(
        textRes = if (showsReadyContent) R.string.ready_step_ready else R.string.ready_step_syncing,
        stepNumber = stepIndex + 1,
    )
}

@StringRes
fun preparationHintRes(
    showsReadyContent: Boolean,
    isPhysicalSessionActive: Boolean,
    awaitingContinuation: Boolean,
    hasFailure: Boolean,
    parametersAlreadyInPlace: Boolean = false,
): Int? = when {
    awaitingContinuation -> R.string.multi_continue_hint
    hasFailure -> R.string.ready_sync_failed_hint
    isPhysicalSessionActive -> null
    showsReadyContent && parametersAlreadyInPlace -> R.string.ready_already_in_place
    showsReadyContent -> R.string.ready_ready_hint
    else -> R.string.ready_syncing_hint
}

fun deviceStatusPresentation(
    phase: GrindSessionCoordinator.Phase,
    systemState: GrinderSystemState?,
    isReadyForStart: Boolean,
    isParameterAdjusting: Boolean,
    isPhysicalSessionActive: Boolean,
    failure: GrindSessionCoordinator.SessionFailure?,
    isConnected: Boolean = true,
): DeviceStatusPresentation = when {
    failure != null -> DeviceStatusPresentation(
        sessionFailureMessageRes(failure),
        DeviceStatusPresentation.Tone.Danger,
    )
    isPhysicalSessionActive -> DeviceStatusPresentation(
        R.string.ready_physical_grinding,
        DeviceStatusPresentation.Tone.Accent,
    )
    phase == GrindSessionCoordinator.Phase.Starting -> DeviceStatusPresentation(
        R.string.state_starting,
        DeviceStatusPresentation.Tone.Muted,
    )
    !isConnected && (phase is GrindSessionCoordinator.Phase.AwaitingSync ||
        phase is GrindSessionCoordinator.Phase.Sending) -> DeviceStatusPresentation(
        R.string.ready_connecting_and_checking,
        DeviceStatusPresentation.Tone.Muted,
    )
    isReadyForStart -> DeviceStatusPresentation(
        R.string.ready_device_ready,
        DeviceStatusPresentation.Tone.Muted,
    )
    isParameterAdjusting -> DeviceStatusPresentation(
        R.string.ready_parameter_adjusting,
        DeviceStatusPresentation.Tone.Muted,
    )
    systemState == GrinderSystemState.Grinding -> DeviceStatusPresentation(
        R.string.grinder_busy,
        DeviceStatusPresentation.Tone.Danger,
    )
    phase is GrindSessionCoordinator.Phase.ReadyToStart -> DeviceStatusPresentation(
        R.string.ready_state_pending,
        DeviceStatusPresentation.Tone.Muted,
    )
    else -> DeviceStatusPresentation(
        R.string.ready_preparing,
        DeviceStatusPresentation.Tone.Muted,
    )
}

/**
 * Pure presentation resolver matching iOS `RootTabView` + `ReadyView` + `SessionView` +
 * `SessionCompletionView`.
 *
 * The live composable passes the coordinator's computed getters so private adjustment/control
 * flags are respected; defaults derive conservative equivalents directly from [state] for tests.
 */
fun resolveSessionScreenModel(
    state: GrindSessionCoordinator.State,
    drinkName: String,
    profileName: String = "",
    beanNames: List<String> = emptyList(),
    grinderName: String = "CRYSTAL",
    isAppControlDisabled: Boolean = false,
    currentStep: GrindStep? = state.multiStepRun?.plan?.steps?.getOrNull(
        state.multiStepRun?.currentStepIndex ?: -1,
    ) ?: state.preparedStep,
    isParameterAdjusting: Boolean = false,
    isReadyForStart: Boolean = (!state.isConnected ||
        state.systemState?.isKnownSafeIdle == true) &&
        state.phase is GrindSessionCoordinator.Phase.ReadyToStart,
    isPhysicalSessionActive: Boolean = state.isConnected &&
        state.systemState == GrinderSystemState.Grinding &&
        state.phase != GrindSessionCoordinator.Phase.Starting &&
        state.phase !is GrindSessionCoordinator.Phase.Grinding &&
        state.phase != GrindSessionCoordinator.Phase.Sending,
    canStopFromApp: Boolean = state.multiStepRun?.let {
        it.activeOrigin == SessionOrigin.appInitiated && !isAppControlDisabled
    } ?: !isPhysicalSessionActive,
): SessionScreenModel {
    val phase = state.phase
    val run = state.multiStepRun
    val stepProgress = run?.let { StepProgress(it.currentStepIndex + 1, it.plan.steps.size) }
    val pushed = state.pushedParameters?.let { ParameterTriplet(it.grind, it.motor, it.feed) }

    if (phase is GrindSessionCoordinator.Phase.Grinding) {
        return SessionScreenModel.Grinding(
            startedAt = phase.startedAt,
            drinkName = drinkName,
            profileName = profileName,
            beanNames = beanNames,
            grinderName = grinderName,
            pushedParameters = pushed,
            stepProgress = stepProgress,
            showDoNotQuit = run != null,
            canStopFromApp = canStopFromApp,
            stopMessageRes = if (run == null) R.string.session_stop_message else R.string.multi_stop_message,
            sessionResultError = state.sessionResultError,
        )
    }

    if (phase == GrindSessionCoordinator.Phase.CompletedWithoutRecord) {
        val finished = run?.transition as? MultiStepRunState.Transition.Finished
        return SessionScreenModel.CompletedWithoutRecord(
            isIncomplete = finished?.status == RunStatus.incomplete,
            executedSteps = finished?.let { run.outcomes.size },
            plannedSteps = finished?.let { run.plan.steps.size },
        )
    }

    val isPreparation = run?.hasStarted == true || shouldShowPreparation(state)
    if (!isPreparation) return SessionScreenModel.Empty

    val hasVerifiedParameters = phase is GrindSessionCoordinator.Phase.ReadyToStart ||
        phase == GrindSessionCoordinator.Phase.Starting
    val showsReadyContent = phase == GrindSessionCoordinator.Phase.Starting || isReadyForStart
    val awaitingContinuation = run?.transition is MultiStepRunState.Transition.AwaitingContinuation
    val phaseFailure = (phase as? GrindSessionCoordinator.Phase.Failure)?.error
    val failure = phaseFailure?.takeUnless {
        isPhysicalSessionActive && it == GrindSessionCoordinator.SessionFailure.ReadyResyncRequired
    }
    val hasFailure = failure != null
    val nextSyncAtMillis = (run?.transition as? MultiStepRunState.Transition.Waiting)?.nextSyncAtMillis

    return SessionScreenModel.Preparation(
        drinkName = drinkName,
        profileName = profileName,
        beanNames = beanNames,
        grinderName = grinderName,
        currentStep = currentStep,
        pushedParameters = pushed,
        stepProgress = stepProgress,
        showDoNotQuit = run != null,
        heading = preparationHeading(
            currentStep = currentStep,
            stepIndex = run?.currentStepIndex ?: 0,
            showsReadyContent = showsReadyContent,
            isPhysicalSessionActive = isPhysicalSessionActive,
            awaitingContinuation = awaitingContinuation,
            hasFailure = hasFailure,
        ),
        hintRes = preparationHintRes(
            showsReadyContent = showsReadyContent,
            isPhysicalSessionActive = isPhysicalSessionActive,
            awaitingContinuation = awaitingContinuation,
            hasFailure = hasFailure,
            parametersAlreadyInPlace = state.parametersAlreadyInPlace,
        ),
        nextSyncAtMillis = nextSyncAtMillis,
        deviceStatus = deviceStatusPresentation(
            phase = phase,
            systemState = state.systemState,
            isReadyForStart = isReadyForStart,
            isParameterAdjusting = isParameterAdjusting,
            isPhysicalSessionActive = isPhysicalSessionActive,
            failure = failure,
            isConnected = state.isConnected,
        ),
        isReadyForStart = isReadyForStart,
        hasVerifiedParameters = hasVerifiedParameters,
        hasFailure = hasFailure,
        isConnected = state.isConnected,
        showUnknownSystemState = state.systemState is GrinderSystemState.Unknown,
        awaitingContinuation = awaitingContinuation,
        canContinue = state.isConnected && state.systemState == GrinderSystemState.Idle,
        canResync = state.pushedParameters != null,
        showStartControls = !isPhysicalSessionActive && !awaitingContinuation,
        showPhysicalStartPrompt = isAppControlDisabled && isReadyForStart,
        backAction = GrindSessionCoordinator.preparationBackActionFor(phase, run?.hasStarted == true),
        startError = state.startError,
        failure = failure,
    )
}
