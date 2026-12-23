package com.yanglinkui.bochoy.grinder.session

import com.yanglinkui.bochoy.grinder.core.ble.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import java.time.Instant
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionForegroundPolicyTest {
    private val parameters = GrindParameters(830, 1200, 88)

    @Test
    fun ordinaryBrowsingReadyAndTerminalStatesNeedNoService() {
        assertFalse(SessionForegroundPolicy.requiresForeground(GrindSessionCoordinator.State()))
        listOf<GrindSessionCoordinator.Phase>(
            GrindSessionCoordinator.Phase.AwaitingSync,
            GrindSessionCoordinator.Phase.ReadyToStart(parameters),
            GrindSessionCoordinator.Phase.CompletedWithoutRecord,
            GrindSessionCoordinator.Phase.Failure(
                GrindSessionCoordinator.SessionFailure.PushUnconfirmed,
            ),
        ).forEach { phase ->
            assertFalse(
                SessionForegroundPolicy.requiresForeground(
                    GrindSessionCoordinator.State(phase = phase, pushedParameters = parameters),
                ),
            )
        }
    }

    @Test
    fun activeCommandsAndGrindingNeedService() {
        listOf<GrindSessionCoordinator.Phase>(
            GrindSessionCoordinator.Phase.Sending,
            GrindSessionCoordinator.Phase.Starting,
            GrindSessionCoordinator.Phase.Grinding(Instant.EPOCH),
        ).forEach { phase ->
            assertTrue(
                SessionForegroundPolicy.requiresForeground(
                    GrindSessionCoordinator.State(phase = phase, pushedParameters = parameters),
                ),
            )
        }
    }

    @Test
    fun onlyStartedMultiStepCountdownKeepsServiceWithoutAnActivePhase() {
        val plan = GrindStepPlan.of(listOf(GrindStep.DEFAULT, GrindStep.DEFAULT.copy(grind = 840)))
        val prepared = MultiStepRunState(plan)
        assertFalse(
            SessionForegroundPolicy.requiresForeground(
                GrindSessionCoordinator.State(multiStepRun = prepared),
            ),
        )
        val waiting = prepared.copy(
            hasStarted = true,
            currentStepIndex = 1,
            transition = MultiStepRunState.Transition.Waiting(3_000),
        )
        assertTrue(
            SessionForegroundPolicy.requiresForeground(
                GrindSessionCoordinator.State(multiStepRun = waiting),
            ),
        )
        assertFalse(
            SessionForegroundPolicy.requiresForeground(
                GrindSessionCoordinator.State(
                    multiStepRun = waiting.copy(
                        transition = MultiStepRunState.Transition.AwaitingContinuation,
                    ),
                ),
            ),
        )
        assertTrue(
            SessionForegroundPolicy.requiresForeground(
                GrindSessionCoordinator.State(
                    multiStepRun = waiting.copy(
                        transition = MultiStepRunState.Transition.AwaitingContinuation,
                    ),
                    isReadOnlyRecoveryActive = true,
                ),
            ),
        )
    }
}
