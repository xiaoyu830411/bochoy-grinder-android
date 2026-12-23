package com.yanglinkui.bochoy.grinder.session

import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.domain.SessionSummary

/** App-only ordered run state. The grinder itself only ever holds one step. */
data class MultiStepRunState(
    val plan: GrindStepPlan,
    val currentStepIndex: Int = 0,
    val outcomes: List<RunStepSnapshot> = emptyList(),
    val hasStarted: Boolean = false,
    val activeOrigin: SessionOrigin? = null,
    val includesPhysicalStep: Boolean = false,
    val recordingEnabledAtFirstAppStart: Boolean? = null,
    val abandonsRemaining: Boolean = false,
    val transition: Transition? = null,
) {
    sealed interface Transition {
        data class Waiting(val nextSyncAtMillis: Long) : Transition
        data object AwaitingContinuation : Transition
        data class Finished(val status: RunStatus) : Transition
    }

    fun markStarted(origin: SessionOrigin): MultiStepRunState = copy(
        hasStarted = true,
        activeOrigin = origin,
        includesPhysicalStep = includesPhysicalStep || origin == SessionOrigin.physicalButton,
    )

    fun abandonRemainingSteps(): MultiStepRunState = copy(abandonsRemaining = true)

    fun captureRecordingPreferenceIfNeeded(enabled: Boolean): MultiStepRunState =
        if (recordingEnabledAtFirstAppStart == null) {
            copy(recordingEnabledAtFirstAppStart = enabled)
        } else {
            this
        }

    fun completeActiveStep(summary: SessionSummary): MultiStepRunState = copy(
        outcomes = outcomes + RunStepSnapshot(
            step = plan.steps[currentStepIndex],
            startedAt = summary.startedAt,
            endedAt = summary.endedAt,
            origin = summary.origin,
            manuallyStopped = summary.manuallyStopped,
        ),
        activeOrigin = null,
    )

    fun waitForNextStep(nextSyncAtMillis: Long): MultiStepRunState = copy(
        currentStepIndex = currentStepIndex + 1,
        transition = Transition.Waiting(nextSyncAtMillis),
    )

    fun requireContinuation(): MultiStepRunState =
        if (transition is Transition.Waiting) copy(transition = Transition.AwaitingContinuation) else this

    fun restartWait(nextSyncAtMillis: Long): MultiStepRunState =
        copy(transition = Transition.Waiting(nextSyncAtMillis))

    fun interruptForDisconnect(): MultiStepRunState =
        if (transition is Transition.Finished) this else copy(
            activeOrigin = null,
            transition = Transition.AwaitingContinuation,
        )

    fun markSynchronizingCurrentStep(): MultiStepRunState = copy(transition = null)

    fun finish(status: RunStatus): MultiStepRunState = copy(transition = Transition.Finished(status))
}
