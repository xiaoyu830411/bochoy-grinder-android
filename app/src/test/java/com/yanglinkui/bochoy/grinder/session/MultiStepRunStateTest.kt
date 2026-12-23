package com.yanglinkui.bochoy.grinder.session

import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.domain.SessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiStepRunStateTest {
    @Test
    fun physicalOriginAndRecordingPreferenceAreSticky() {
        val initial = MultiStepRunState(plan())
        val started = initial
            .captureRecordingPreferenceIfNeeded(true)
            .markStarted(SessionOrigin.physicalButton)
        val capturedAgain = started.captureRecordingPreferenceIfNeeded(false)

        assertTrue(started.hasStarted)
        assertTrue(started.includesPhysicalStep)
        assertEquals(SessionOrigin.physicalButton, started.activeOrigin)
        assertEquals(true, capturedAgain.recordingEnabledAtFirstAppStart)
    }

    @Test
    fun completedStepUsesActualPlanSnapshotAndAdvancesInOrder() {
        val summary = SessionSummary(
            origin = SessionOrigin.appInitiated,
            manuallyStopped = false,
            startedAt = 100,
            endedAt = 160,
        )
        val completed = MultiStepRunState(plan())
            .markStarted(SessionOrigin.appInitiated)
            .completeActiveStep(summary)
        val waiting = completed.waitForNextStep(nextSyncAtMillis = 3_160)

        assertEquals(1, completed.outcomes.size)
        assertEquals(830, completed.outcomes.single().step.grind)
        assertEquals(100, completed.outcomes.single().startedAt)
        assertNull(completed.activeOrigin)
        assertEquals(1, waiting.currentStepIndex)
        assertEquals(MultiStepRunState.Transition.Waiting(3_160), waiting.transition)
    }

    @Test
    fun disconnectRequiresContinuationUnlessAlreadyFinished() {
        val started = MultiStepRunState(plan()).markStarted(SessionOrigin.appInitiated)
        val interrupted = started.interruptForDisconnect()
        assertNull(interrupted.activeOrigin)
        assertEquals(MultiStepRunState.Transition.AwaitingContinuation, interrupted.transition)

        val finished = started.finish(RunStatus.complete).interruptForDisconnect()
        assertEquals(MultiStepRunState.Transition.Finished(RunStatus.complete), finished.transition)
    }

    @Test
    fun nonWaitingTransitionCannotBeChangedToContinuation() {
        val state = MultiStepRunState(plan())
        assertEquals(state, state.requireContinuation())
    }

    private fun plan() = GrindStepPlan.of(
        listOf(
            GrindStep.DEFAULT,
            GrindStep.DEFAULT.copy(grind = 900, doseGrams = null),
        ),
    )
}
