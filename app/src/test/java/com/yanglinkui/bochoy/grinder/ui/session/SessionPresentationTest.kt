package com.yanglinkui.bochoy.grinder.ui.session

import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.core.ble.GrindParameters as BleGrindParameters
import com.yanglinkui.bochoy.grinder.core.ble.GrinderSystemState
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.domain.SessionSummary
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.Phase
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.PreparationBackAction
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.SessionFailure
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.State
import com.yanglinkui.bochoy.grinder.session.MultiStepRunState
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPresentationTest {

    @Test
    fun sessionFailureMapsToExistingStringResources() {
        val expected = mapOf(
            SessionFailure.GrinderNotConnected to R.string.grinder_not_connected,
            SessionFailure.GrinderBusy to R.string.grinder_busy,
            SessionFailure.ReadyStatePending to R.string.ready_state_pending,
            SessionFailure.PushNotInPlace to R.string.push_not_in_place,
            SessionFailure.PushUnconfirmed to R.string.push_unconfirmed,
            SessionFailure.ReadyResyncRequired to R.string.ready_resync_required,
            SessionFailure.StartFailed to R.string.start_failed,
            SessionFailure.StartUnconfirmed to R.string.start_unconfirmed,
            SessionFailure.SessionUnconfirmed to R.string.session_unconfirmed,
        )
        assertEquals(SessionFailure.entries.size, expected.size)
        for ((failure, res) in expected) {
            assertEquals(res, sessionFailureMessageRes(failure))
        }

        assertEquals(R.string.grinder_not_connected, sessionFailureMessageRes("grinder.not.connected"))
        assertEquals(R.string.grinder_busy, sessionFailureMessageRes("grinder.busy"))
        assertEquals(R.string.ready_state_pending, sessionFailureMessageRes("ready.statePending"))
        assertEquals(R.string.push_not_in_place, sessionFailureMessageRes("push.not.in.place"))
        assertEquals(R.string.push_unconfirmed, sessionFailureMessageRes("push.unconfirmed"))
        assertEquals(R.string.ready_resync_required, sessionFailureMessageRes("ready.resyncRequired"))
        assertEquals(R.string.start_failed, sessionFailureMessageRes("start.failed"))
        assertEquals(R.string.start_unconfirmed, sessionFailureMessageRes("start.unconfirmed"))
        assertEquals(R.string.session_unconfirmed, sessionFailureMessageRes("session.unconfirmed"))
        assertNull(sessionFailureMessageRes("unknown.key"))
        assertNull(sessionFailureMessageRes(null as String?))
    }

    @Test
    fun formattingHelpersMatchIosConventions() {
        assertEquals("18 g", formatReferenceDose(18.0))
        assertEquals("18.5 g", formatReferenceDose(18.5))
        assertEquals("—", formatReferenceDose(null))
        assertEquals("—", formatReferenceDose(Double.NaN))

        assertEquals("Daily · Yirgacheffe · Gesha", formatProfileAndBeans("Daily", listOf("Yirgacheffe", "Gesha")))
        assertEquals("Daily", formatProfileAndBeans("Daily", emptyList()))
        assertEquals("Yirgacheffe", formatProfileAndBeans("", listOf("Yirgacheffe")))
        assertEquals("", formatProfileAndBeans("", emptyList()))

        assertEquals("CRYSTAL", resolveGrinderDisplayName(""))
        assertEquals("CRYSTAL", resolveGrinderDisplayName(null, "  "))
        assertEquals("Kitchen", resolveGrinderDisplayName(null, "Kitchen"))
        assertEquals("Paired", resolveGrinderDisplayName("Paired", "Kitchen"))

        assertEquals(3, remainingSyncSeconds(3_000L, 0L))
        assertEquals(3, remainingSyncSeconds(3_000L, 1L))
        assertEquals(1, remainingSyncSeconds(3_000L, 2_500L))
        assertEquals(0, remainingSyncSeconds(3_000L, 3_000L))
        assertEquals(0, remainingSyncSeconds(3_000L, 4_000L))
    }

    @Test
    fun idleWithoutSnapshotIsEmptyAndCoverFlagsMatchPhases() {
        val idle = State()
        assertEquals(SessionScreenModel.Empty, resolveSessionScreenModel(idle, "Latte"))
        assertFalse(shouldShowSessionCover(idle))
        assertFalse(shouldShowPreparation(idle))

        val awaiting = idle.copy(
            phase = Phase.AwaitingSync,
            pushedParameters = BleGrindParameters(830, 1200, 88),
            preparedStep = GrindStep.DEFAULT,
        )
        assertFalse(shouldShowSessionCover(awaiting))
        assertTrue(shouldShowPreparation(awaiting))

        val grinding = awaiting.copy(phase = Phase.Grinding(Instant.parse("2026-01-01T00:00:00Z")))
        assertTrue(shouldShowSessionCover(grinding))
        assertFalse(shouldShowPreparation(grinding))

        val completed = State(phase = Phase.CompletedWithoutRecord)
        assertTrue(shouldShowSessionCover(completed))
        assertFalse(shouldShowPreparation(completed))
    }

    @Test
    fun singleStepPreparationSyncingAdjustingAndReadyStates() {
        val base = State(
            phase = Phase.AwaitingSync,
            isConnected = true,
            systemState = GrinderSystemState.Idle,
            pushedParameters = BleGrindParameters(830, 1200, 88),
            preparedStep = GrindStep.DEFAULT,
        )
        val awaiting = resolveSessionScreenModel(base, "Latte") as SessionScreenModel.Preparation
        assertEquals(PreparationHeading(R.string.ready_step_syncing, 1), awaiting.heading)
        assertEquals(R.string.ready_syncing_hint, awaiting.hintRes)
        assertEquals(R.string.ready_preparing, awaiting.deviceStatus.textRes)
        assertFalse(awaiting.isReadyForStart)
        assertFalse(awaiting.hasVerifiedParameters)
        assertEquals(PreparationBackAction.CancelPreparation, awaiting.backAction)

        val adjusting = resolveSessionScreenModel(
            base.copy(phase = Phase.Sending, systemState = GrinderSystemState.Grinding),
            "Latte",
            isParameterAdjusting = true,
        ) as SessionScreenModel.Preparation
        assertEquals(R.string.ready_parameter_adjusting, adjusting.deviceStatus.textRes)
        assertEquals(DeviceStatusPresentation.Tone.Muted, adjusting.deviceStatus.tone)
        assertFalse(adjusting.isPhysicalSessionActiveOrFailure())

        val busy = resolveSessionScreenModel(
            base.copy(phase = Phase.Sending, systemState = GrinderSystemState.Grinding),
            "Latte",
            isParameterAdjusting = false,
        ) as SessionScreenModel.Preparation
        assertEquals(R.string.grinder_busy, busy.deviceStatus.textRes)
        assertEquals(DeviceStatusPresentation.Tone.Danger, busy.deviceStatus.tone)

        val ready = resolveSessionScreenModel(
            base.copy(phase = Phase.ReadyToStart(BleGrindParameters(830, 1200, 88))),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(PreparationHeading(R.string.ready_step_ready, 1), ready.heading)
        assertEquals(R.string.ready_ready_hint, ready.hintRes)
        assertEquals(R.string.ready_device_ready, ready.deviceStatus.textRes)
        assertTrue(ready.isReadyForStart)
        assertTrue(ready.hasVerifiedParameters)
        assertFalse(ready.showPhysicalStartPrompt)

        val physicalOnlyPrompt = resolveSessionScreenModel(
            base.copy(phase = Phase.ReadyToStart(BleGrindParameters(830, 1200, 88))),
            "Latte",
            isAppControlDisabled = true,
        ) as SessionScreenModel.Preparation
        assertTrue(physicalOnlyPrompt.showStartControls)
        assertTrue(physicalOnlyPrompt.showPhysicalStartPrompt)

        val unknown = resolveSessionScreenModel(
            base.copy(
                phase = Phase.ReadyToStart(BleGrindParameters(830, 1200, 88)),
                systemState = GrinderSystemState.Unknown(2),
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertFalse(unknown.isReadyForStart)
        assertTrue(unknown.showUnknownSystemState)
        assertEquals(R.string.ready_state_pending, unknown.deviceStatus.textRes)
    }

    @Test
    fun offlineReadyAlreadyInPlaceAndOnDemandConnectionMatchRecoveryPresentation() {
        val parameters = BleGrindParameters(830, 1200, 88)
        val readyState = State(
            phase = Phase.ReadyToStart(parameters),
            isConnected = false,
            systemState = null,
            pushedParameters = parameters,
            preparedStep = GrindStep.DEFAULT,
        )
        val offlineReady = resolveSessionScreenModel(
            readyState,
            "Latte",
        ) as SessionScreenModel.Preparation
        assertTrue(offlineReady.isReadyForStart)
        assertEquals(R.string.ready_device_ready, offlineReady.deviceStatus.textRes)

        val alreadyInPlace = resolveSessionScreenModel(
            readyState.copy(isConnected = true, systemState = GrinderSystemState.Idle)
                .copy(parametersAlreadyInPlace = true),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(R.string.ready_already_in_place, alreadyInPlace.hintRes)
        assertTrue(alreadyInPlace.isReadyForStart)

        val connecting = resolveSessionScreenModel(
            readyState.copy(phase = Phase.AwaitingSync),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(R.string.ready_connecting_and_checking, connecting.deviceStatus.textRes)
        assertFalse(connecting.hasFailure)
    }

    @Test
    fun physicalSessionSuppressesOnlyResyncFailure() {
        val parameters = BleGrindParameters(830, 1200, 88)
        val base = State(
            isConnected = true,
            systemState = GrinderSystemState.Grinding,
            pushedParameters = parameters,
            preparedStep = GrindStep.DEFAULT,
        )
        val resync = resolveSessionScreenModel(
            base.copy(phase = Phase.Failure(SessionFailure.ReadyResyncRequired)),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertFalse(resync.hasFailure)
        assertEquals(PreparationHeading(R.string.ready_physical_grinding), resync.heading)
        assertEquals(R.string.ready_physical_grinding, resync.deviceStatus.textRes)

        val parameterFailure = resolveSessionScreenModel(
            base.copy(phase = Phase.Failure(SessionFailure.PushNotInPlace)),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertTrue(parameterFailure.hasFailure)
        assertEquals(SessionFailure.PushNotInPlace, parameterFailure.failure)
        assertEquals(PreparationHeading(R.string.ready_sync_failed_heading), parameterFailure.heading)
        assertEquals(R.string.push_not_in_place, parameterFailure.deviceStatus.textRes)
    }

    @Test
    fun pushAndSessionUnconfirmedRemainDistinctReadOnlyRecoveryStates() {
        val parameters = BleGrindParameters(830, 1200, 88)
        val push = resolveSessionScreenModel(
            State(
                phase = Phase.Failure(SessionFailure.PushUnconfirmed),
                isConnected = false,
                pushedParameters = parameters,
                preparedStep = GrindStep.DEFAULT,
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(SessionFailure.PushUnconfirmed, push.failure)
        assertTrue(push.canResync)

        val startedAt = Instant.parse("2026-01-01T00:00:10Z")
        val grinding = resolveSessionScreenModel(
            State(
                phase = Phase.Grinding(startedAt),
                isConnected = false,
                sessionResultError = SessionFailure.SessionUnconfirmed,
            ),
            "Latte",
        ) as SessionScreenModel.Grinding
        assertEquals(startedAt, grinding.startedAt)
        assertEquals(SessionFailure.SessionUnconfirmed, grinding.sessionResultError)
    }

    @Test
    fun startingStaysOnReadyPageWithBackHidden() {
        val starting = resolveSessionScreenModel(
            State(
                phase = Phase.Starting,
                isConnected = true,
                systemState = GrinderSystemState.Idle,
                pushedParameters = BleGrindParameters(830, 1200, 88),
                preparedStep = GrindStep.DEFAULT,
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(PreparationHeading(R.string.ready_step_ready, 1), starting.heading)
        assertEquals(R.string.state_starting, starting.deviceStatus.textRes)
        assertTrue(starting.hasVerifiedParameters)
        assertFalse(starting.isReadyForStart)
        assertEquals(PreparationBackAction.Hidden, starting.backAction)
    }

    @Test
    fun syncFailureAndDisconnectKeepOnDemandRetryAvailable() {
        val failed = State(
            phase = Phase.Failure(SessionFailure.PushNotInPlace),
            isConnected = true,
            systemState = GrinderSystemState.Idle,
            pushedParameters = BleGrindParameters(830, 1200, 88),
            preparedStep = GrindStep.DEFAULT,
        )
        val model = resolveSessionScreenModel(failed, "Latte") as SessionScreenModel.Preparation
        assertEquals(PreparationHeading(R.string.ready_sync_failed_heading), model.heading)
        assertEquals(R.string.ready_sync_failed_hint, model.hintRes)
        assertEquals(R.string.push_not_in_place, model.deviceStatus.textRes)
        assertEquals(DeviceStatusPresentation.Tone.Danger, model.deviceStatus.tone)
        assertTrue(model.hasFailure)
        assertTrue(model.canResync)
        assertFalse(model.isReadyForStart)

        val disconnected = resolveSessionScreenModel(
            failed.copy(
                phase = Phase.Failure(SessionFailure.GrinderNotConnected),
                isConnected = false,
                systemState = null,
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(R.string.grinder_not_connected, disconnected.deviceStatus.textRes)
        assertTrue(disconnected.canResync)
    }

    @Test
    fun physicalSessionHidesStartAndSuppressesFailureWithoutOfferingAppStop() {
        val state = State(
            phase = Phase.ReadyToStart(BleGrindParameters(830, 1200, 88)),
            isConnected = true,
            systemState = GrinderSystemState.Grinding,
            pushedParameters = BleGrindParameters(830, 1200, 88),
            preparedStep = GrindStep.DEFAULT,
        )
        val model = resolveSessionScreenModel(state, "Latte") as SessionScreenModel.Preparation
        assertEquals(PreparationHeading(R.string.ready_physical_grinding), model.heading)
        assertNull(model.hintRes)
        assertEquals(R.string.ready_physical_grinding, model.deviceStatus.textRes)
        assertEquals(DeviceStatusPresentation.Tone.Accent, model.deviceStatus.tone)
        assertFalse(model.showStartControls)
        assertFalse(model.hasFailure)
        assertEquals(PreparationBackAction.CancelPreparation, model.backAction)
    }

    @Test
    fun multiStepWaitingAndContinuationRequireManualActionAndConfirmAbandon() {
        val plan = GrindStepPlan.of(
            listOf(
                GrindStep(grind = 830, motor = 1200, feed = 88, doseGrams = 18.0),
                GrindStep(grind = 850, motor = 1200, feed = 88, doseGrams = 22.0),
            ),
        )
        val started = MultiStepRunState(plan = plan, hasStarted = true, activeOrigin = SessionOrigin.appInitiated)
            .completeActiveStep(
                SessionSummary(
                    origin = SessionOrigin.appInitiated,
                    manuallyStopped = false,
                    startedAt = 1_000L,
                    endedAt = 21_000L,
                ),
            )
        val waiting = started.waitForNextStep(nextSyncAtMillis = 24_000L)
        val waitingModel = resolveSessionScreenModel(
            State(
                phase = Phase.Idle,
                isConnected = true,
                systemState = GrinderSystemState.Idle,
                multiStepRun = waiting,
                pushedParameters = BleGrindParameters(850, 1200, 88),
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertEquals(StepProgress(2, 2), waitingModel.stepProgress)
        assertTrue(waitingModel.showDoNotQuit)
        assertEquals(PreparationHeading(R.string.ready_step_syncing, 2), waitingModel.heading)
        assertEquals(24_000L, waitingModel.nextSyncAtMillis)
        assertEquals(22.0, waitingModel.currentStep?.doseGrams)
        assertFalse(waitingModel.isReadyForStart)
        assertEquals(PreparationBackAction.ConfirmAbandon, waitingModel.backAction)

        val interrupted = waiting.requireContinuation()
        val continuationModel = resolveSessionScreenModel(
            State(
                phase = Phase.Failure(SessionFailure.ReadyResyncRequired),
                isConnected = true,
                systemState = GrinderSystemState.Idle,
                multiStepRun = interrupted,
                pushedParameters = BleGrindParameters(850, 1200, 88),
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        assertTrue(continuationModel.awaitingContinuation)
        assertEquals(PreparationHeading(R.string.multi_continue_heading), continuationModel.heading)
        assertEquals(R.string.multi_continue_hint, continuationModel.hintRes)
        assertTrue(continuationModel.canContinue)
        assertFalse(continuationModel.showStartControls)
        assertEquals(PreparationBackAction.ConfirmAbandon, continuationModel.backAction)
    }

    @Test
    fun grindingScreenSeparatesAppAndPhysicalStop() {
        val startedAt = Instant.parse("2026-01-01T00:00:10Z")
        val single = resolveSessionScreenModel(
            State(
                phase = Phase.Grinding(startedAt),
                isConnected = true,
                systemState = GrinderSystemState.Grinding,
                pushedParameters = BleGrindParameters(830, 1200, 88),
            ),
            "Latte",
            profileName = "Daily",
            beanNames = listOf("Yirgacheffe"),
        ) as SessionScreenModel.Grinding
        assertEquals(startedAt, single.startedAt)
        assertNull(single.stepProgress)
        assertFalse(single.showDoNotQuit)
        assertTrue(single.canStopFromApp)
        assertEquals(R.string.session_stop_message, single.stopMessageRes)

        val plan = GrindStepPlan.of(listOf(GrindStep.DEFAULT, GrindStep.DEFAULT.copy(grind = 900)))
        val physicalRun = MultiStepRunState(
            plan = plan,
            currentStepIndex = 1,
            hasStarted = true,
            activeOrigin = SessionOrigin.physicalButton,
            includesPhysicalStep = true,
        )
        val physicalGrinding = resolveSessionScreenModel(
            State(
                phase = Phase.Grinding(startedAt),
                isConnected = true,
                systemState = GrinderSystemState.Grinding,
                multiStepRun = physicalRun,
                pushedParameters = BleGrindParameters(900, 1200, 88),
            ),
            "Latte",
            canStopFromApp = false,
        ) as SessionScreenModel.Grinding
        assertFalse(physicalGrinding.canStopFromApp)
        assertEquals(StepProgress(2, 2), physicalGrinding.stepProgress)
        assertEquals(R.string.multi_stop_message, physicalGrinding.stopMessageRes)

        val appRun = physicalRun.copy(activeOrigin = SessionOrigin.appInitiated)
        val appAllowed = resolveSessionScreenModel(
            State(phase = Phase.Grinding(startedAt), multiStepRun = appRun),
            "Latte",
        ) as SessionScreenModel.Grinding
        assertTrue(appAllowed.canStopFromApp)
        val appDisabled = resolveSessionScreenModel(
            State(phase = Phase.Grinding(startedAt), multiStepRun = appRun),
            "Latte",
            isAppControlDisabled = true,
        ) as SessionScreenModel.Grinding
        assertFalse(appDisabled.canStopFromApp)
    }

    @Test
    fun completedWithoutRecordShowsExecutedAndPlannedCountsOnlyForFinishedMultiStep() {
        val single = resolveSessionScreenModel(
            State(phase = Phase.CompletedWithoutRecord),
            "Latte",
        ) as SessionScreenModel.CompletedWithoutRecord
        assertFalse(single.isIncomplete)
        assertNull(single.executedSteps)
        assertNull(single.plannedSteps)

        val plan = GrindStepPlan.of(listOf(GrindStep.DEFAULT, GrindStep.DEFAULT))
        val run = MultiStepRunState(
            plan = plan,
            currentStepIndex = 1,
            outcomes = listOf(
                RunStepSnapshot(
                    step = GrindStep.DEFAULT,
                    startedAt = 1_000L,
                    endedAt = 10_000L,
                    origin = SessionOrigin.physicalButton,
                    manuallyStopped = false,
                ),
            ),
            hasStarted = true,
            includesPhysicalStep = true,
        ).finish(RunStatus.incomplete)

        val multi = resolveSessionScreenModel(
            State(phase = Phase.CompletedWithoutRecord, multiStepRun = run),
            "Latte",
        ) as SessionScreenModel.CompletedWithoutRecord
        assertTrue(multi.isIncomplete)
        assertEquals(1, multi.executedSteps)
        assertEquals(2, multi.plannedSteps)
    }

    private fun SessionScreenModel.Preparation.isPhysicalSessionActiveOrFailure(): Boolean =
        deviceStatus.tone == DeviceStatusPresentation.Tone.Danger && hasFailure
}
