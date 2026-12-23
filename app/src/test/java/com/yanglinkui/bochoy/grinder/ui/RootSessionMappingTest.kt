package com.yanglinkui.bochoy.grinder.ui

import com.yanglinkui.bochoy.grinder.core.ble.FakeGattTransport
import com.yanglinkui.bochoy.grinder.core.ble.GrinderSystemState
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.session.MultiStepRunState
import com.yanglinkui.bochoy.grinder.session.SessionRecordSink
import com.yanglinkui.bochoy.grinder.ui.profiles.ReadyPhase
import com.yanglinkui.bochoy.grinder.ui.profiles.ReadySystemState
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootSessionMappingTest {
    @Test
    fun draftPlanIsMappedWithoutChangingItOrStartingTransport() = kotlinx.coroutines.test.runTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val transport = FakeGattTransport()
            val coordinator = GrindSessionCoordinator(
                transport = transport,
                recordSink = SessionRecordSink { it },
                contextProvider = { RecordFactory.ConfigContext.Empty },
                scope = scope,
            )
            val plan = GrindStepPlan.of(
                listOf(
                    GrindStep(831, 1201, 87, 17.5),
                    GrindStep(900, 1100, 80, null),
                ),
            )
            coordinator.beginPreparation(plan, RecordFactory.ConfigContext.Empty)

            val mapped = coordinator.toProfileSessionUiState(
                coordinator.state.value.copy(systemState = GrinderSystemState.Unknown(7)),
                appControlDisabled = true,
            )

            assertEquals(ReadyPhase.AwaitingSync, mapped.phase)
            assertEquals(ReadySystemState.Unknown, mapped.systemState)
            assertEquals(831, mapped.currentPreparedStep?.grind)
            assertEquals(2, mapped.multiStepRun?.totalSteps)
            assertTrue(mapped.isAppControlDisabled)
            assertFalse(mapped.isReadyForStart)
            assertEquals(plan, coordinator.state.value.multiStepRun?.plan)
            assertTrue(transport.operations().isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun startingAndGrindingOwnSystemBackAsMoveToBackground() {
        assertTrue(shouldMoveSessionToBackground(state(GrindSessionCoordinator.Phase.Starting)))
        assertTrue(
            shouldMoveSessionToBackground(
                state(GrindSessionCoordinator.Phase.Grinding(Instant.EPOCH)),
            ),
        )
        assertFalse(shouldMoveSessionToBackground(state(GrindSessionCoordinator.Phase.Idle)))
        assertFalse(
            shouldMoveSessionToBackground(
                state(GrindSessionCoordinator.Phase.CompletedWithoutRecord),
            ),
        )
    }

    @Test
    fun coverAppearsForStartingGrindingAndStartedMultiStepRun() {
        assertTrue(shouldShowRootSessionLayer(state(GrindSessionCoordinator.Phase.Starting)))
        assertTrue(
            shouldShowRootSessionLayer(
                state(GrindSessionCoordinator.Phase.Grinding(Instant.EPOCH)),
            ),
        )
        val run = MultiStepRunState(GrindStepPlan.of()).markStarted(SessionOrigin.appInitiated)
        assertTrue(
            shouldShowRootSessionLayer(
                GrindSessionCoordinator.State(multiStepRun = run),
            ),
        )
        assertFalse(shouldShowRootSessionLayer(state(GrindSessionCoordinator.Phase.AwaitingSync)))
    }

    @Test
    fun beansProfileBackWorksOfflineButNeverStealsActiveSessionOrPreparationBack() {
        assertTrue(shouldHandleBeansProfileBack(sessionState = null, preparationBackAction = null))
        assertTrue(
            shouldHandleBeansProfileBack(
                sessionState = state(GrindSessionCoordinator.Phase.Idle),
                preparationBackAction = GrindSessionCoordinator.PreparationBackAction.Hidden,
            ),
        )
        assertFalse(
            shouldHandleBeansProfileBack(
                sessionState = state(GrindSessionCoordinator.Phase.AwaitingSync),
                preparationBackAction = GrindSessionCoordinator.PreparationBackAction.CancelPreparation,
            ),
        )
        assertFalse(
            shouldHandleBeansProfileBack(
                sessionState = state(GrindSessionCoordinator.Phase.Starting),
                preparationBackAction = GrindSessionCoordinator.PreparationBackAction.Hidden,
            ),
        )
    }

    private fun state(phase: GrindSessionCoordinator.Phase) =
        GrindSessionCoordinator.State(phase = phase)
}
