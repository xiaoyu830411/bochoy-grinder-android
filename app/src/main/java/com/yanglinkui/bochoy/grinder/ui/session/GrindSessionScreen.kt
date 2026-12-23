package com.yanglinkui.bochoy.grinder.ui.session

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlinx.coroutines.launch

/**
 * Unified full-screen grinding preparation / verified-ready / running / no-record completion flow.
 *
 * Mirrors iOS `RootTabView` + `ReadyView` + `MultiStepRunView` + `SessionView` +
 * `SessionCompletionView` on top of [GrindSessionCoordinator].
 *
 * ## Host contract
 * - Collects [GrindSessionCoordinator.state] with `collectAsStateWithLifecycle()`; never creates
 *   BLE objects or starts the motor automatically.
 * - The only automatic device call is the single `LaunchedEffect` invoking
 *   `coordinator.synchronizePreparedParameters()` when a prepared step/plan enters the Ready page
 *   (the coordinator itself no-ops unless `phase == AwaitingSync`).
 * - **Preparation back**:
 *   - Before first start: `cancelPreparation()` then [onExit] (no confirmation, never writes STOP).
 *   - After a multi-step run has started: shows the abandon confirmation sheet -> `endRemainingSteps()`
 *     (never writes STOP).
 * - **Starting / Grinding**: exposes no back button and registers no `BackHandler`. The parent owns
 *   system-back (move app to background without leaving the session or writing STOP).
 * - **CompletedWithoutRecord**: top-left back or system-back calls `dismissCompletedSession()` then
 *   [onExit]. Never offers quick capture.
 * - **Recorded completion**: when `state.showsQuickCapture` is true:
 *   - If [quickCaptureRepository] is `null` (default), invokes [onOpenQuickCapture] once per record
 *     id and clears `showsQuickCapture`. The parent decides where to present quick capture (for
 *     example, navigating to the Records tab with `quickCaptureRecordId`). [onExit] is intentionally
 *     NOT called automatically here so a parent navigation push is never immediately popped.
 *   - If [quickCaptureRepository] is non-null, presents [SessionQuickCaptureSheet] inline and calls
 *     [onExit] after dismissal when no other session screen is active.
 *
 * @param isAppControlDisabled Mirrors iOS physical-only mode (profile setting / child lock). The
 *   coordinator keeps this flag private, so the parent passes its current value here.
 * @param showAccessibleActionButtons When true, renders an extra visible Start/Stop button under
 *   the slide control (iOS only shows this for VoiceOver). Defaults to false because
 *   `SlideActionControl` already exposes TalkBack / keyboard / switch-access click semantics.
 */
@Composable
fun GrindSessionScreen(
    coordinator: GrindSessionCoordinator,
    drinkName: String,
    profileName: String,
    beanNames: List<String>,
    grinderName: String,
    onExit: () -> Unit,
    onOpenQuickCapture: (GrindRecord) -> Unit,
    modifier: Modifier = Modifier,
    isAppControlDisabled: Boolean = false,
    quickCaptureRepository: LibraryRepository? = null,
    showAccessibleActionButtons: Boolean = false,
) {
    val state by coordinator.state.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()
    var hasPresentedSession by rememberSaveable { mutableStateOf(false) }

    // Reading coordinator's live getters during recomposition is safe because `state` changes on
    // every phase / systemState / pushedParameters update that can change these values.
    val model = resolveSessionScreenModel(
        state = state,
        drinkName = drinkName,
        profileName = profileName,
        beanNames = beanNames,
        grinderName = resolveGrinderDisplayName(grinderName, coordinator.deviceName),
        isAppControlDisabled = isAppControlDisabled,
        currentStep = coordinator.currentPreparedStep,
        isParameterAdjusting = coordinator.isParameterAdjusting,
        isReadyForStart = coordinator.isReadyForStart,
        isPhysicalSessionActive = coordinator.isPhysicalSessionActive,
        canStopFromApp = coordinator.canStopFromApp,
    )

    SideEffect {
        if (model !is SessionScreenModel.Empty) {
            hasPresentedSession = true
        }
    }

    val quickCaptureRecord = state.completedRecord?.takeIf { state.showsQuickCapture }
    if (quickCaptureRepository == null) {
        LaunchedEffect(quickCaptureRecord?.id) {
            if (quickCaptureRecord != null) {
                coordinator.dismissQuickCapture()
                onOpenQuickCapture(quickCaptureRecord)
            }
        }
    }

    LaunchedEffect(hasPresentedSession, model, quickCaptureRecord?.id) {
        if (hasPresentedSession && model is SessionScreenModel.Empty && quickCaptureRecord == null) {
            onExit()
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = BochoyColors.Background,
        contentColor = BochoyColors.Ink,
    ) {
        when (model) {
            is SessionScreenModel.Preparation -> {
                // Keyed on the prepared plan/step rather than `phase` so moving AwaitingSync ->
                // Sending does not cancel an in-flight synchronization.
                LaunchedEffect(coordinator, state.multiStepRun?.plan, state.preparedStep) {
                    coordinator.synchronizePreparedParameters()
                }
                PreparationReadyContent(
                    model = model,
                    onCancelPreparation = {
                        coordinator.cancelPreparation()
                    },
                    onConfirmAbandon = {
                        coordinator.endRemainingSteps()
                    },
                    onContinue = {
                        coroutineScope.launch { coordinator.continueToNextStep() }
                    },
                    onResync = {
                        coroutineScope.launch { coordinator.retryPreparation() }
                    },
                    onRecheck = {
                        coroutineScope.launch { coordinator.recheckParameters() }
                    },
                    onStart = {
                        coroutineScope.launch { coordinator.start() }
                    },
                    onAcknowledgeStartError = {
                        coordinator.acknowledgeStartFailure()
                    },
                    showAccessibleStartButton = showAccessibleActionButtons,
                )
            }

            is SessionScreenModel.Grinding -> GrindingSessionContent(
                model = model,
                onStop = { coordinator.stop() },
                onRecheck = {
                    coroutineScope.launch { coordinator.recheckSessionResult() }
                },
                showAccessibleStopButton = showAccessibleActionButtons,
            )

            is SessionScreenModel.CompletedWithoutRecord -> CompletedWithoutRecordContent(
                model = model,
                onBack = {
                    coordinator.dismissCompletedSession()
                },
            )

            SessionScreenModel.Empty -> Unit
        }

        if (quickCaptureRepository != null && quickCaptureRecord != null) {
            SessionQuickCaptureSheet(
                record = quickCaptureRecord,
                repository = quickCaptureRepository,
                onDismiss = { coordinator.dismissQuickCapture() },
            )
        }
    }
}
