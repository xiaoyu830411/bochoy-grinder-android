package com.yanglinkui.bochoy.grinder.session

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT
import com.yanglinkui.bochoy.grinder.core.ble.DiagnosticLog
import com.yanglinkui.bochoy.grinder.core.ble.GATTTransport
import com.yanglinkui.bochoy.grinder.core.ble.GrindParameters
import com.yanglinkui.bochoy.grinder.core.ble.GrinderCommandException
import com.yanglinkui.bochoy.grinder.core.ble.GrinderCommandStep
import com.yanglinkui.bochoy.grinder.core.ble.GrinderController
import com.yanglinkui.bochoy.grinder.core.ble.GrinderControllerException
import com.yanglinkui.bochoy.grinder.core.ble.GrinderSystemState
import com.yanglinkui.bochoy.grinder.core.ble.LoggingGATTTransport
import com.yanglinkui.bochoy.grinder.core.ble.ParameterPushOutcome
import com.yanglinkui.bochoy.grinder.core.ble.SessionEvent
import com.yanglinkui.bochoy.grinder.core.ble.SessionOrigin as BleSessionOrigin
import com.yanglinkui.bochoy.grinder.core.ble.SessionSummary as BleSessionSummary
import com.yanglinkui.bochoy.grinder.core.ble.SessionTracker
import com.yanglinkui.bochoy.grinder.core.ble.SessionTrackerSnapshot
import com.yanglinkui.bochoy.grinder.core.ble.StopOutcome
import com.yanglinkui.bochoy.grinder.core.ble.TransportException
import com.yanglinkui.bochoy.grinder.domain.GrindParameters as DomainGrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.domain.SessionSummary
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/**
 * Connection -> verified parameter sync -> manual start -> real SYS_STATE driven session.
 * A GATT write response never proves a motor action, and reconnect never writes or starts automatically.
 */
class GrindSessionCoordinator(
    private val transport: GATTTransport? = null,
    private val recordSink: SessionRecordSink,
    private val contextProvider: suspend () -> RecordFactory.ConfigContext,
    private val isAppControlDisabled: () -> Boolean = { false },
    private val isRecordingEnabled: () -> Boolean = { true },
    private val ensureConnection: (suspend () -> Unit)? = null,
    private val diagnostics: DiagnosticLog? = null,
    private val now: () -> Instant = { Instant.now() },
    private val stepDelay: Duration = 3.seconds,
    private val pollDelay: Duration = 300.milliseconds,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    sealed interface Phase {
        data object Idle : Phase
        data object AwaitingSync : Phase
        data object Sending : Phase
        data class ReadyToStart(val parameters: GrindParameters) : Phase
        data object Starting : Phase
        data class Grinding(val startedAt: Instant) : Phase
        data object CompletedWithoutRecord : Phase
        data class Failure(val error: SessionFailure) : Phase
    }

    enum class PreparationBackAction { Hidden, CancelPreparation, ConfirmAbandon }

    enum class SessionFailure {
        GrinderNotConnected,
        GrinderBusy,
        ReadyStatePending,
        PushNotInPlace,
        PushUnconfirmed,
        ReadyResyncRequired,
        StartFailed,
        StartUnconfirmed,
        SessionUnconfirmed,
    }

    data class State(
        val phase: Phase = Phase.Idle,
        val startError: SessionFailure? = null,
        val sessionResultError: SessionFailure? = null,
        val isConnected: Boolean = false,
        val isReadOnlyRecoveryActive: Boolean = false,
        val systemState: GrinderSystemState? = null,
        val multiStepRun: MultiStepRunState? = null,
        val pushedParameters: GrindParameters? = null,
        val parametersAlreadyInPlace: Boolean = false,
        val preparedStep: GrindStep? = null,
        val completedRecord: GrindRecord? = null,
        val showsQuickCapture: Boolean = false,
    )

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    private var phase: Phase
        get() = mutableState.value.phase
        set(value) = mutableState.update { it.copy(phase = value) }
    private var startError: SessionFailure?
        get() = mutableState.value.startError
        set(value) = mutableState.update { it.copy(startError = value) }
    private var sessionResultError: SessionFailure?
        get() = mutableState.value.sessionResultError
        set(value) = mutableState.update { it.copy(sessionResultError = value) }
    private var isConnected: Boolean
        get() = mutableState.value.isConnected
        set(value) = mutableState.update { it.copy(isConnected = value) }
    private var isReadOnlyRecoveryActive: Boolean
        get() = mutableState.value.isReadOnlyRecoveryActive
        set(value) = mutableState.update { it.copy(isReadOnlyRecoveryActive = value) }
    private var systemState: GrinderSystemState?
        get() = mutableState.value.systemState
        set(value) = mutableState.update { it.copy(systemState = value) }
    private var multiStepRun: MultiStepRunState?
        get() = mutableState.value.multiStepRun
        set(value) = mutableState.update { it.copy(multiStepRun = value) }
    private var pushedParameters: GrindParameters?
        get() = mutableState.value.pushedParameters
        set(value) = mutableState.update { it.copy(pushedParameters = value) }
    private var parametersAlreadyInPlace: Boolean
        get() = mutableState.value.parametersAlreadyInPlace
        set(value) = mutableState.update { it.copy(parametersAlreadyInPlace = value) }
    private var preparedStep: GrindStep?
        get() = mutableState.value.preparedStep
        set(value) = mutableState.update { it.copy(preparedStep = value) }
    private var completedRecord: GrindRecord?
        get() = mutableState.value.completedRecord
        set(value) = mutableState.update { it.copy(completedRecord = value) }
    private var showsQuickCapture: Boolean
        get() = mutableState.value.showsQuickCapture
        set(value) = mutableState.update { it.copy(showsQuickCapture = value) }

    val currentPreparedStep: GrindStep?
        get() = multiStepRun?.plan?.steps?.getOrNull(multiStepRun?.currentStepIndex ?: -1) ?: preparedStep
    val hasVerifiedParameters: Boolean
        get() = phase is Phase.ReadyToStart || phase == Phase.Starting
    val isParameterAdjusting: Boolean
        get() = phase == Phase.Sending && parameterAdjustmentInProgress
    val isReadyForStart: Boolean
        get() = phase is Phase.ReadyToStart && (!isConnected || systemState?.isKnownSafeIdle == true)
    val isPhysicalSessionActive: Boolean
        get() {
            if (!isConnected || systemState != GrinderSystemState.Grinding || parameterAdjustmentInProgress) {
                return false
            }
            return phase != Phase.Starting && phase !is Phase.Grinding
        }
    val canStopFromApp: Boolean
        get() = multiStepRun?.let {
            it.activeOrigin == SessionOrigin.appInitiated && !isAppControlDisabled()
        } ?: !isPhysicalSessionActive
    val hasActiveOperation: Boolean
        get() {
            if (isReadOnlyRecoveryActive || isPhysicalSessionActive) return true
            multiStepRun?.let { run ->
                if (run.hasStarted && run.transition !is MultiStepRunState.Transition.Finished) {
                    return true
                }
            }
            return when (phase) {
                Phase.AwaitingSync,
                Phase.Sending,
                is Phase.ReadyToStart,
                Phase.Starting,
                is Phase.Grinding,
                -> true
                Phase.Idle,
                Phase.CompletedWithoutRecord,
                is Phase.Failure,
                -> false
            }
        }
    val preparationBackAction: PreparationBackAction
        get() = preparationBackActionFor(phase, multiStepRun?.hasStarted == true)

    var deviceName: String? = null
    var onDisconnect: (() -> Unit)? = null
    var onQuickCapture: ((GrindRecord) -> Unit)? = null

    private inner class Connection(val generation: Long, rawTransport: GATTTransport) {
        val transport = diagnostics?.let { LoggingGATTTransport(rawTransport, it) } ?: rawTransport
        val controller = GrinderController(transport, diagnostics)
        val trackerScope = CoroutineScope(
            scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]),
        )
        val tracker = SessionTracker(transport, now, diagnostics, trackerScope)
        var eventsTask: Job? = null
        var stateTask: Job? = null
        var systemStateRevision = 0L
        var didDisconnect = false
    }

    private var connection: Connection? = null
    private var retainedTrackerSnapshot: SessionTrackerSnapshot? = null
    private var connectionGeneration = 0L
    private var recordsCurrentAppSession = true
    private var pushedContext: RecordFactory.ConfigContext? = null
    private var parameterAdjustmentInProgress = false
    private var shouldVerifyParametersOnIdle = false
    private var physicalGrinderName: String? = null
    private var closing = false

    private var nextStepTask: Job? = null
    private var parameterStateTask: Job? = null
    private var verificationTask: Job? = null
    private var nextStepRecoveryTask: Job? = null
    private var startRecoveryTask: Deferred<Unit>? = null
    private var grindingRecoveryTask: Deferred<Result<Unit>>? = null
    private var parameterSyncGeneration = 0
    private var nextStepGeneration = 0

    suspend fun connect() {
        val direct = transport ?: throw TransportException.NotConnected
        if (isConnected && connection != null) return
        attach(direct)
    }

    /** Attaches one newly opened transport without replacing this stable coordinator. */
    suspend fun attach(transport: GATTTransport) {
        if (closing) throw TransportException.NotConnected
        val previous = connection
        val snapshot = previous?.tracker?.captureSnapshot() ?: retainedTrackerSnapshot
        if (previous != null) invalidateConnection(previous)

        val created = Connection(++connectionGeneration, transport)
        connection = created
        retainedTrackerSnapshot = null
        try {
            created.controller.initialize()
            snapshot?.let(created.tracker::restoreSnapshot)
            parameterAdjustmentInProgress = created.tracker.snapshot.value.isParameterAdjustmentInProgress
            created.eventsTask = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    created.tracker.events.collect { event ->
                        if (connection === created) handle(event)
                    }
                } finally {
                    if (connection === created && !closing) handleDisconnect(created)
                }
            }
            created.stateTask = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                created.tracker.systemStates.collect { state ->
                    if (connection === created) {
                        created.systemStateRevision++
                        updateSystemState(state)
                    }
                }
            }
            created.tracker.start()
            isConnected = true
            systemState = created.controller.snapshot.value.state
                ?: throw GrinderControllerException.SystemStateUnavailable
            if (snapshot == null && phase == Phase.Failure(SessionFailure.GrinderNotConnected) &&
                pushedParameters == null
            ) {
                phase = Phase.Idle
            }
            diagnostics?.log(
                DiagnosticLog.Level.INFO,
                "CONNECTION",
                "connected device=${deviceName ?: "—"} generation=${created.generation}",
            )
        } catch (error: Throwable) {
            if (connection === created) {
                invalidateConnection(created)
                phase = if (pushedParameters == null && multiStepRun == null) {
                    Phase.Idle
                } else {
                    Phase.Failure(SessionFailure.GrinderNotConnected)
                }
            }
            throw error
        }
    }

    fun detach() {
        connection?.let(::handleDisconnect)
    }

    /** Foregrounding alone never connects; only unresolved active sessions resume read-only checks. */
    fun onForeground() {
        if (grindingRecoveryTask?.isActive == true) return
        if (phase is Phase.Grinding) {
            scope.launch { recheckSessionResult() }
        }
    }

    private val controller: GrinderController
        get() = connection?.controller ?: throw TransportException.NotConnected
    private val tracker: SessionTracker
        get() = connection?.tracker ?: throw TransportException.NotConnected

    private suspend fun requireConnection(): Connection {
        if (!isConnected || connection == null) {
            val provider = ensureConnection ?: throw TransportException.NotConnected
            provider()
        }
        return connection?.takeIf { isConnected } ?: throw TransportException.NotConnected
    }

    private fun invalidateConnection(target: Connection) {
        if (connection === target) connection = null
        target.eventsTask?.cancel()
        target.stateTask?.cancel()
        target.tracker.close()
        isConnected = false
        systemState = null
    }

    private suspend fun readFreshState(target: Connection): GrinderSystemState {
        val revisionBeforeRead = target.systemStateRevision
        val read = target.controller.readSystemState()
        if (connection !== target || !isConnected) throw TransportException.Disconnected
        if (target.systemStateRevision == revisionBeforeRead) {
            mergeActiveSystemState(target, read)
            return read
        }
        // A notification arrived while the read was in flight; its newer revision wins.
        return systemState ?: read
    }

    private fun mergeActiveSystemState(target: Connection, state: GrinderSystemState) {
        if (connection !== target) return
        systemState = state
        target.tracker.handleActiveSystemStateRead(state)
    }

    /** Parameter readback and a freshly known idle state are mandatory before ReadyToStart. */
    suspend fun send(parameters: GrindParameters) {
        send(parameters, notWrittenReconnectsRemaining = 1)
    }

    private suspend fun send(parameters: GrindParameters, notWrittenReconnectsRemaining: Int) {
        if (!isConnected) {
            try {
                ensureConnection?.invoke() ?: throw TransportException.NotConnected
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                phase = Phase.Failure(SessionFailure.GrinderNotConnected)
                return
            }
        }
        if (!isConnected || connection == null) {
            phase = Phase.Failure(SessionFailure.GrinderNotConnected)
            return
        }
        if (phase is Phase.Grinding) return
        parameterSyncGeneration++
        val generation = parameterSyncGeneration
        parameterStateTask?.cancel()
        verificationTask?.cancel()
        phase = Phase.Sending
        shouldVerifyParametersOnIdle = false
        parametersAlreadyInPlace = false
        pushedParameters = parameters
        if (multiStepRun == null) pushedContext = currentContext()
        pushParameters(parameters, generation, notWrittenReconnectsRemaining)
    }

    private suspend fun pushParameters(
        parameters: GrindParameters,
        generation: Int,
        notWrittenReconnectsRemaining: Int,
    ) {
        if (generation != parameterSyncGeneration || phase != Phase.Sending) return
        var commandConnection: Connection? = null
        var commandStateRevision = 0L
        try {
            val target = requireConnection()
            commandConnection = target
            commandStateRevision = target.systemStateRevision
            val outcome = target.controller.pushAllForAdjustment(
                parameters = parameters,
                onParameterAdjustment = {
                    if (connection === target) {
                        parameterAdjustmentInProgress = true
                        target.tracker.markParameterAdjustment()
                    }
                },
                onParameterAdjustmentCancelled = {
                    if (connection === target) target.tracker.cancelParameterAdjustment()
                    parameterAdjustmentInProgress = false
                },
            )
            if (generation != parameterSyncGeneration || phase != Phase.Sending ||
                connection !== target
            ) {
                return
            }
            diagnostics?.log(DiagnosticLog.Level.INFO, "COMMAND", "parametersSent")
            shouldVerifyParametersOnIdle = true
            when (outcome) {
                is ParameterPushOutcome.AlreadyInPlace -> {
                    parameterAdjustmentInProgress = false
                    if (commandStateRevision == target.systemStateRevision) {
                        systemState = outcome.state
                    }
                    if (systemState?.isKnownSafeIdle == true) {
                        parametersAlreadyInPlace = true
                        phase = Phase.ReadyToStart(parameters)
                    } else {
                        phase = Phase.Failure(
                            if (systemState == GrinderSystemState.Grinding) {
                                SessionFailure.GrinderBusy
                            } else {
                                SessionFailure.ReadyStatePending
                            },
                        )
                    }
                }
                ParameterPushOutcome.AdjustmentStarted -> {
                    systemState = target.controller.snapshot.value.state
                    if (!parameterAdjustmentInProgress) {
                        verifyFinalParameters(parameters, generation)
                    } else {
                        startParameterStatePolling(generation)
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: GrinderCommandException.NotWritten) {
            if (connection !== commandConnection) return
            val cause = error.error
            if (notWrittenReconnectsRemaining > 0 && !isConnected &&
                cause is GrinderControllerException.ParameterTransportFailed
            ) {
                val run = multiStepRun
                if (run != null && run.hasStarted && run.currentStepIndex > 0) {
                    multiStepRun = run.interruptForDisconnect()
                    startNextStepRecovery()
                } else {
                    send(parameters, notWrittenReconnectsRemaining - 1)
                }
                return
            }
            if (generation == parameterSyncGeneration && phase == Phase.Sending) {
                if (cause is GrinderControllerException.UnsafeParameterState) {
                    val resolvedState = if (commandConnection?.systemStateRevision == commandStateRevision) {
                        cause.state
                    } else {
                        systemState
                    }
                    failParameterPreparation(resolvedState, generation)
                } else {
                    cancelParameterAdjustment()
                    phase = Phase.Failure(SessionFailure.PushNotInPlace)
                }
            }
            diagnostics?.log(DiagnosticLog.Level.ERROR, "COMMAND", "parametersNotWritten error=${error.message}")
        } catch (error: GrinderCommandException.WriteUnknown) {
            if (connection !== commandConnection) return
            diagnostics?.log(
                DiagnosticLog.Level.WARNING,
                "COMMAND",
                "parameterWriteUnknown step=${error.step}; recovery=readOnly",
            )
            if (generation == parameterSyncGeneration && phase == Phase.Sending) {
                shouldVerifyParametersOnIdle = true
                recoverUnknownParameterWrite(parameters)
            }
        } catch (error: Exception) {
            if (generation == parameterSyncGeneration && phase == Phase.Sending) {
                cancelParameterAdjustment()
                phase = Phase.Failure(SessionFailure.PushNotInPlace)
            }
            diagnostics?.log(DiagnosticLog.Level.ERROR, "COMMAND", "parametersFailed error=${error.message}")
        }
    }

    private fun failParameterPreparation(state: GrinderSystemState?, generation: Int) {
        if (generation != parameterSyncGeneration || phase != Phase.Sending) return
        systemState = state
        cancelParameterAdjustment()
        phase = Phase.Failure(
            if (state == GrinderSystemState.Grinding) {
                SessionFailure.GrinderBusy
            } else {
                SessionFailure.ReadyStatePending
            },
        )
    }

    private fun recoverUnknownParameterWrite(parameters: GrindParameters) {
        parameterSyncGeneration++
        val generation = parameterSyncGeneration
        phase = Phase.Sending
        verifyFinalParameters(parameters, generation)
    }

    suspend fun beginPreparation(parameters: GrindParameters) {
        preparedStep = GrindStep.fromParameters(parameters.toDomain())
        pushedParameters = parameters
        pushedContext = currentContext()
        multiStepRun = null
        phase = Phase.AwaitingSync
    }

    suspend fun beginPreparation(plan: GrindStepPlan) {
        multiStepRun = if (plan.steps.size > 1) MultiStepRunState(plan) else null
        preparedStep = plan.firstStep
        pushedParameters = plan.parameters.toBle()
        pushedContext = currentContext()
        phase = Phase.AwaitingSync
    }

    fun beginPreparation(plan: GrindStepPlan, context: RecordFactory.ConfigContext) {
        multiStepRun = if (plan.steps.size > 1) MultiStepRunState(plan) else null
        preparedStep = plan.firstStep
        pushedParameters = plan.parameters.toBle()
        pushedContext = context.copy(grinderName = deviceName ?: context.grinderName)
        phase = Phase.AwaitingSync
    }

    suspend fun synchronizePreparedParameters() {
        if (phase != Phase.AwaitingSync) return
        pushedParameters?.let { send(it) }
    }

    suspend fun retryPreparation() {
        if (multiStepRun?.transition is MultiStepRunState.Transition.AwaitingContinuation) {
            continueToNextStep()
            return
        }
        val run = multiStepRun
        if (run != null && run.hasStarted && run.currentStepIndex > 0 &&
            run.activeOrigin == null && run.currentStepIndex < run.plan.steps.size &&
            isConnected && systemState == GrinderSystemState.Idle
        ) {
            multiStepRun = run.restartWait(now().toEpochMilli() + stepDelay.inWholeMilliseconds)
            phase = Phase.Idle
            scheduleNextStepSynchronization()
            return
        }
        pushedParameters?.let { send(it) }
    }

    suspend fun continueToNextStep() {
        val run = multiStepRun ?: return
        if (!isConnected || systemState != GrinderSystemState.Idle || !run.hasStarted ||
            run.activeOrigin != null || run.currentStepIndex >= run.plan.steps.size ||
            run.transition !is MultiStepRunState.Transition.AwaitingContinuation
        ) {
            return
        }
        multiStepRun = run.restartWait(now().toEpochMilli() + stepDelay.inWholeMilliseconds)
        phase = Phase.Idle
        scheduleNextStepSynchronization()
    }

    /** Restores only snapshots. The user must explicitly resynchronize; no BLE command is sent here. */
    fun restorePreparation(previous: GrindSessionCoordinator) {
        if (previous.phase == Phase.CompletedWithoutRecord) {
            multiStepRun = previous.multiStepRun
            recordsCurrentAppSession = previous.recordsCurrentAppSession
            phase = Phase.CompletedWithoutRecord
            return
        }
        pushedParameters = previous.pushedParameters ?: return
        preparedStep = previous.preparedStep
        pushedContext = previous.pushedContext
        multiStepRun = previous.multiStepRun
        if (multiStepRun?.hasStarted == true) {
            multiStepRun = multiStepRun?.interruptForDisconnect()
        }
        recordsCurrentAppSession = previous.recordsCurrentAppSession
        phase = Phase.Failure(SessionFailure.ReadyResyncRequired)
    }

    fun endRemainingSteps() {
        val run = multiStepRun ?: return
        if (!run.hasStarted || run.activeOrigin != null) return
        when (phase) {
            Phase.Starting, is Phase.Grinding, Phase.CompletedWithoutRecord -> return
            else -> scope.launch { finalizeMultiStepRun(RunStatus.incomplete) }
        }
    }

    /** Leaves preparation only. This never writes STOP or clears device parameters. */
    fun cancelPreparation() {
        if (multiStepRun?.hasStarted == true) return
        when (phase) {
            Phase.AwaitingSync, Phase.Sending, is Phase.ReadyToStart, is Phase.Failure -> Unit
            else -> return
        }
        parameterSyncGeneration++
        pushedParameters = null
        preparedStep = null
        pushedContext = null
        multiStepRun = null
        cancelParameterAdjustment()
        startError = null
        phase = Phase.Idle
    }

    suspend fun start() {
        start(notWrittenReconnectsRemaining = 1)
    }

    private suspend fun start(notWrittenReconnectsRemaining: Int) {
        if (isAppControlDisabled() || phase !is Phase.ReadyToStart) return
        if (!isConnected) {
            try {
                ensureConnection?.invoke() ?: throw TransportException.NotConnected
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                // Match the committed iOS start entry: stay ready without claiming a start failure.
                return
            }
        }
        val target = connection?.takeIf { isConnected } ?: return
        val parameters = (phase as? Phase.ReadyToStart)?.parameters ?: return
        startError = null
        val run = multiStepRun
        if (run != null) {
            val updated = run.captureRecordingPreferenceIfNeeded(isRecordingEnabled())
            recordsCurrentAppSession = updated.recordingEnabledAtFirstAppStart ?: true
            multiStepRun = updated
        } else {
            recordsCurrentAppSession = isRecordingEnabled()
        }
        phase = Phase.Starting
        try {
            target.controller.start(
                onSmartStart = {
                    if (connection === target) target.tracker.markAppInitiatedStart()
                },
            )
            if (connection !== target) return
            diagnostics?.log(DiagnosticLog.Level.INFO, "COMMAND", "smartStart")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (connection !== target) return
            if (notWrittenReconnectsRemaining > 0 && !isConnected &&
                error is GrinderCommandException.NotWritten &&
                error.error is GrinderControllerException.ParameterTransportFailed
            ) {
                phase = Phase.ReadyToStart(parameters)
                start(notWrittenReconnectsRemaining - 1)
                return
            }
            if (error is GrinderCommandException.WriteUnknown &&
                error.step == GrinderCommandStep.SMART_START
            ) {
                recoverUnknownStart(parameters)
                return
            }
            if (phase == Phase.Starting) {
                systemState = target.controller.snapshot.value.state
                target.tracker.cancelAppInitiatedStart()
                if (!isConnected || phase != Phase.Starting) return
                phase = Phase.ReadyToStart(parameters)
                val controllerError = (error as? GrinderCommandException.NotWritten)?.error ?: error
                startError = if (controllerError is GrinderControllerException.UnsafeStartState &&
                    controllerError.state == GrinderSystemState.Grinding
                ) {
                    SessionFailure.GrinderBusy
                } else {
                    SessionFailure.StartFailed
                }
            }
            diagnostics?.log(DiagnosticLog.Level.ERROR, "COMMAND", "startFailed error=${error.message}")
        }
    }

    private suspend fun recoverUnknownStart(parameters: GrindParameters) {
        startRecoveryTask?.let {
            it.await()
            return
        }
        val task = scope.async(start = CoroutineStart.LAZY) {
            performUnknownStartRecovery(parameters)
        }
        startRecoveryTask = task
        task.start()
        try {
            task.await()
        } finally {
            if (startRecoveryTask === task) startRecoveryTask = null
        }
    }

    private suspend fun performUnknownStartRecovery(parameters: GrindParameters) {
        if (phase is Phase.Grinding) return
        phase = Phase.Starting
        val schedule = ResultCheckSchedule()
        while (phase == Phase.Starting) {
            if (!isConnected) {
                try {
                    requireConnection()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    when (val next = schedule.recordFailedCheck(requiresReconnect = true)) {
                        is ResultCheckSchedule.NextCheck.Retry -> sleep(next.delay)
                        ResultCheckSchedule.NextCheck.Failed -> {
                            phase = Phase.ReadyToStart(parameters)
                            startError = SessionFailure.StartFailed
                            return
                        }
                    }
                    continue
                }
            }
            val target = connection ?: throw TransportException.NotConnected
            try {
                val state = readFreshState(target)
                schedule.recordSuccessfulCheck()
                when (state) {
                    GrinderSystemState.Grinding -> return
                    GrinderSystemState.Idle -> {
                        phase = Phase.ReadyToStart(parameters)
                        startError = SessionFailure.StartUnconfirmed
                        return
                    }
                    is GrinderSystemState.Unknown -> {
                        phase = Phase.ReadyToStart(parameters)
                        startError = SessionFailure.StartFailed
                        return
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val requiresReconnect = !isConnected
                when (val next = schedule.recordFailedCheck(requiresReconnect)) {
                    is ResultCheckSchedule.NextCheck.Retry -> {
                        val delay = if (requiresReconnect && schedule.consecutiveFailures == 1) {
                            Duration.ZERO
                        } else {
                            next.delay
                        }
                        if (delay > Duration.ZERO) sleep(delay)
                    }
                    ResultCheckSchedule.NextCheck.Failed -> {
                        phase = Phase.ReadyToStart(parameters)
                        startError = SessionFailure.StartFailed
                        return
                    }
                }
            }
        }
    }

    /** STOP is BOOT_SIGN=4 only; completion still waits for the real idle state. */
    suspend fun stop() {
        val run = multiStepRun
        if (run != null) {
            if (isAppControlDisabled() || run.activeOrigin != SessionOrigin.appInitiated) return
        } else if (isPhysicalSessionActive) {
            return
        }
        if (!isConnected) ensureConnection?.invoke() ?: throw TransportException.NotConnected
        if (!isConnected) throw TransportException.NotConnected
        val currentRun = multiStepRun
        if (currentRun != null) {
            if (isAppControlDisabled() || currentRun.activeOrigin != SessionOrigin.appInitiated) return
        } else if (isPhysicalSessionActive) {
            return
        }
        multiStepRun = currentRun?.abandonRemainingSteps()
        val target = requireConnection()
        try {
            when (
                target.controller.stop(
                    onStopRequested = {
                        if (connection === target) target.tracker.markManualStopRequested()
                    },
                )
            ) {
                StopOutcome.StopWritten ->
                    diagnostics?.log(DiagnosticLog.Level.INFO, "COMMAND", "stopCommand")
                StopOutcome.AlreadyIdle -> Unit
            }
        } catch (error: GrinderCommandException.WriteUnknown) {
            if (error.step != GrinderCommandStep.STOP) throw error
            recoverGrindingResult()
            if (phase is Phase.Grinding) {
                throw GrinderCommandException.WriteUnknown(GrinderCommandStep.STOP, error.cause)
            }
        }
    }

    private suspend fun recoverGrindingResult() {
        grindingRecoveryTask?.let {
            it.await().getOrThrow()
            return
        }
        val task = scope.async(start = CoroutineStart.LAZY) {
            try {
                performGrindingRecovery()
                Result.success(Unit)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
        grindingRecoveryTask = task
        task.start()
        try {
            task.await().getOrThrow()
        } finally {
            if (grindingRecoveryTask === task) grindingRecoveryTask = null
        }
    }

    private suspend fun performGrindingRecovery() {
        sessionResultError = null
        isReadOnlyRecoveryActive = true
        val schedule = ResultCheckSchedule()
        try {
            while (phase is Phase.Grinding) {
                if (!isConnected) {
                    try {
                        requireConnection()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        when (val next = schedule.recordFailedCheck(requiresReconnect = true)) {
                            is ResultCheckSchedule.NextCheck.Retry -> sleep(next.delay)
                            ResultCheckSchedule.NextCheck.Failed -> {
                                sessionResultError = SessionFailure.SessionUnconfirmed
                                throw GrinderCommandException.WriteUnknown(GrinderCommandStep.STOP, error)
                            }
                        }
                        continue
                    }
                }
                val target = connection ?: throw TransportException.NotConnected
                try {
                    val state = readFreshState(target)
                    schedule.recordSuccessfulCheck()
                    diagnostics?.log(
                        DiagnosticLog.Level.INFO,
                        "SESSION",
                        "sessionRecovered state=$state",
                    )
                    return
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (error is GrinderCommandException) throw error
                    val requiresReconnect = !isConnected
                    when (val next = schedule.recordFailedCheck(requiresReconnect)) {
                        is ResultCheckSchedule.NextCheck.Retry -> {
                            val delay = if (requiresReconnect && schedule.consecutiveFailures == 1) {
                                Duration.ZERO
                            } else {
                                next.delay
                            }
                            if (delay > Duration.ZERO) sleep(delay)
                        }
                        ResultCheckSchedule.NextCheck.Failed -> {
                            sessionResultError = SessionFailure.SessionUnconfirmed
                            throw GrinderCommandException.WriteUnknown(GrinderCommandStep.STOP, error)
                        }
                    }
                }
            }
        } finally {
            isReadOnlyRecoveryActive = false
        }
    }

    fun acknowledgeStartFailure() {
        startError = null
    }

    fun dismissCompletedSession() {
        if (phase != Phase.CompletedWithoutRecord) return
        multiStepRun = null
        phase = Phase.Idle
    }

    fun dismissQuickCapture() {
        showsQuickCapture = false
    }

    fun close() {
        if (closing) return
        closing = true
        parameterSyncGeneration++
        nextStepGeneration++
        nextStepTask?.cancel()
        parameterStateTask?.cancel()
        verificationTask?.cancel()
        nextStepRecoveryTask?.cancel()
        startRecoveryTask?.cancel()
        grindingRecoveryTask?.cancel()
        connection?.let(::invalidateConnection)
    }

    /** Read-only recovery for a push whose transport result never became knowable. */
    suspend fun recheckParameters() {
        if (phase != Phase.Failure(SessionFailure.PushUnconfirmed)) return
        val parameters = pushedParameters ?: return
        parameterSyncGeneration++
        val generation = parameterSyncGeneration
        phase = Phase.Sending
        verifyFinalParameters(parameters, generation).join()
    }

    /** Rechecks an existing App session without writing START or STOP. */
    suspend fun recheckSessionResult() {
        if (phase !is Phase.Grinding) return
        try {
            recoverGrindingResult()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // The grinding phase and its explicit recheck action remain available.
        }
    }

    private fun cancelParameterAdjustment() {
        parameterStateTask?.cancel()
        parameterStateTask = null
        verificationTask?.cancel()
        parameterAdjustmentInProgress = false
        shouldVerifyParametersOnIdle = false
        connection?.tracker?.cancelParameterAdjustment()
    }

    private fun startParameterStatePolling(generation: Int) {
        parameterStateTask?.cancel()
        parameterStateTask = scope.launch {
            val schedule = ResultCheckSchedule()
            var nextDelay: Duration? = null
            while (true) {
                val wait = nextDelay ?: if (isConnected) pollDelay else Duration.ZERO
                nextDelay = null
                if (wait > Duration.ZERO) sleep(wait)
                if (generation != parameterSyncGeneration || !parameterAdjustmentInProgress ||
                    phase != Phase.Sending
                ) {
                    return@launch
                }
                if (!isConnected) {
                    try {
                        requireConnection()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        when (val next = schedule.recordFailedCheck(requiresReconnect = true)) {
                            is ResultCheckSchedule.NextCheck.Retry -> {
                                nextDelay = next.delay
                                continue
                            }
                            ResultCheckSchedule.NextCheck.Failed -> {
                                failParameterAdjustment(SessionFailure.PushUnconfirmed, generation)
                                return@launch
                            }
                        }
                    }
                }
                val target = connection ?: throw TransportException.NotConnected
                try {
                    val state = readFreshState(target)
                    if (generation != parameterSyncGeneration || phase != Phase.Sending ||
                        !parameterAdjustmentInProgress
                    ) {
                        return@launch
                    }
                    schedule.recordSuccessfulCheck()
                    when (state) {
                        GrinderSystemState.Idle -> {
                            target.tracker.completeParameterAdjustmentFromActiveRead()
                            return@launch
                        }
                        GrinderSystemState.Grinding -> continue
                        is GrinderSystemState.Unknown -> {
                            failParameterAdjustment(SessionFailure.ReadyStatePending, generation)
                            return@launch
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (generation != parameterSyncGeneration || phase != Phase.Sending) return@launch
                    if (error is GrinderControllerException.SystemStateUnavailable) {
                        failParameterAdjustment(SessionFailure.PushUnconfirmed, generation)
                        return@launch
                    }
                    val requiresReconnect = !isConnected
                    when (val next = schedule.recordFailedCheck(requiresReconnect)) {
                        is ResultCheckSchedule.NextCheck.Retry -> {
                            nextDelay = if (requiresReconnect && schedule.consecutiveFailures == 1) {
                                Duration.ZERO
                            } else {
                                next.delay
                            }
                        }
                        ResultCheckSchedule.NextCheck.Failed -> {
                            failParameterAdjustment(SessionFailure.PushUnconfirmed, generation)
                            return@launch
                        }
                    }
                }
            }
        }
    }

    private fun failParameterAdjustment(failure: SessionFailure, generation: Int) {
        if (generation != parameterSyncGeneration || phase != Phase.Sending) return
        parameterStateTask?.cancel()
        parameterStateTask = null
        verificationTask?.cancel()
        connection?.tracker?.cancelParameterAdjustment()
        if (generation != parameterSyncGeneration || phase != Phase.Sending) return
        parameterAdjustmentInProgress = false
        shouldVerifyParametersOnIdle = false
        phase = Phase.Failure(failure)
    }

    /** First read is immediate; only real mismatch uses the 3-second/11-round retry window. */
    private fun verifyFinalParameters(parameters: GrindParameters, generation: Int): Job {
        shouldVerifyParametersOnIdle = false
        verificationTask?.cancel()
        val task = scope.launch {
            var attempt = 1
            val schedule = ResultCheckSchedule()
            val deadline = now().plusSeconds(3)
            var lastMismatch: GrinderControllerException.NotInPlace? = null
            while (generation == parameterSyncGeneration && phase == Phase.Sending) {
                if (!isConnected) {
                    try {
                        requireConnection()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        when (val next = schedule.recordFailedCheck(requiresReconnect = true)) {
                            is ResultCheckSchedule.NextCheck.Retry -> sleep(next.delay)
                            ResultCheckSchedule.NextCheck.Failed -> {
                                phase = Phase.Failure(SessionFailure.PushUnconfirmed)
                                logFinalVerificationFailure(error, schedule.consecutiveFailures)
                                return@launch
                            }
                        }
                        continue
                    }
                    continue
                }
                if (lastMismatch != null && now() > deadline) {
                    phase = Phase.Failure(SessionFailure.PushNotInPlace)
                    logFinalVerificationFailure(lastMismatch!!, attempt - 1)
                    return@launch
                }
                val target = connection ?: throw TransportException.NotConnected
                try {
                    val stateRevision = target.systemStateRevision
                    target.controller.verifyParameters(parameters)
                    if (generation != parameterSyncGeneration || phase != Phase.Sending) return@launch
                    if (!isConnected) {
                        throw GrinderControllerException.ParameterTransportFailed(
                            CrystalGATT.Characteristic.FEED_RPM,
                            TransportException.Disconnected,
                        )
                    }
                    val activelyReadState = target.controller.snapshot.value.state
                    if (stateRevision == target.systemStateRevision) systemState = activelyReadState
                    if (systemState?.isKnownSafeIdle == true) {
                        target.tracker.completeParameterAdjustmentFromActiveRead()
                        if (generation != parameterSyncGeneration || phase != Phase.Sending ||
                            !isConnected
                        ) {
                            return@launch
                        }
                        phase = Phase.ReadyToStart(parameters)
                    } else {
                        phase = Phase.Failure(
                            if (systemState == GrinderSystemState.Grinding) {
                                SessionFailure.GrinderBusy
                            } else {
                                SessionFailure.ReadyStatePending
                            },
                        )
                    }
                    return@launch
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (generation != parameterSyncGeneration || phase != Phase.Sending) return@launch
                    val unreadable = error is GrinderControllerException.ParameterTransportFailed ||
                        error is GrinderControllerException.ParameterDecodeFailed
                    if (unreadable) {
                        val requiresReconnect = !isConnected
                        when (val next = schedule.recordFailedCheck(requiresReconnect)) {
                            is ResultCheckSchedule.NextCheck.Retry -> {
                                val delay = if (requiresReconnect && schedule.consecutiveFailures == 1) {
                                    Duration.ZERO
                                } else {
                                    next.delay
                                }
                                if (delay > Duration.ZERO) sleep(delay)
                                continue
                            }
                            ResultCheckSchedule.NextCheck.Failed -> {
                                phase = Phase.Failure(SessionFailure.PushUnconfirmed)
                                logFinalVerificationFailure(error, schedule.consecutiveFailures)
                                return@launch
                            }
                        }
                    }
                    if (error is GrinderControllerException.NotInPlace) {
                        schedule.recordSuccessfulCheck()
                        if (attempt < 11 && now() < deadline) {
                            lastMismatch = error
                            attempt++
                            sleep(pollDelay)
                            continue
                        }
                    }
                    if (error is GrinderControllerException.UnsafeParameterState) {
                        systemState = error.state
                        phase = Phase.Failure(
                            if (error.state == GrinderSystemState.Grinding) {
                                SessionFailure.GrinderBusy
                            } else {
                                SessionFailure.ReadyStatePending
                            },
                        )
                    } else {
                        phase = Phase.Failure(SessionFailure.PushNotInPlace)
                    }
                    logFinalVerificationFailure(error, attempt)
                    return@launch
                }
            }
        }
        verificationTask = task
        return task
    }

    private fun logFinalVerificationFailure(error: Throwable, attempts: Int) {
        val details = when (error) {
            is GrinderControllerException.NotInPlace ->
                "kind=mismatch characteristic=${error.characteristic} expected=${error.expected} " +
                    "actual=${error.actual} attempts=$attempts"
            is GrinderControllerException.ParameterTransportFailed ->
                "kind=transport characteristic=${error.characteristic} attempts=$attempts"
            is GrinderControllerException.ParameterDecodeFailed ->
                "kind=decode characteristic=${error.characteristic} attempts=$attempts"
            else -> "error=${error.message} attempts=$attempts"
        }
        diagnostics?.log(DiagnosticLog.Level.ERROR, "COMMAND", "parametersFailed $details")
    }

    private fun scheduleNextStepSynchronization() {
        nextStepGeneration++
        val generation = nextStepGeneration
        val stepIndex = multiStepRun?.currentStepIndex ?: return
        nextStepTask?.cancel()
        nextStepTask = scope.launch {
            val idleCheckCount = if (stepIndex > 0) 2 else 1
            repeat(idleCheckCount) { checkIndex ->
                try {
                    sleep(stepDelay)
                } catch (error: CancellationException) {
                    throw error
                }
                if (generation != nextStepGeneration) return@launch
                val run = multiStepRun ?: return@launch
                if (run.currentStepIndex != stepIndex ||
                    run.transition !is MultiStepRunState.Transition.Waiting || !isConnected
                ) {
                    return@launch
                }
                val target = connection ?: return@launch
                try {
                    val state = target.controller.readSystemState()
                    if (generation != nextStepGeneration) return@launch
                    val current = multiStepRun ?: return@launch
                    if (current.currentStepIndex != stepIndex ||
                        current.transition !is MultiStepRunState.Transition.Waiting || !isConnected
                    ) {
                        return@launch
                    }
                    systemState = state
                    if (state != GrinderSystemState.Idle) {
                        interruptNextStepSynchronization()
                        return@launch
                    }
                    if (checkIndex + 1 < idleCheckCount) {
                        multiStepRun = current.restartWait(now().toEpochMilli() + stepDelay.inWholeMilliseconds)
                        return@repeat
                    }
                    val synchronizing = current.markSynchronizingCurrentStep()
                    multiStepRun = synchronizing
                    send(synchronizing.plan.steps[stepIndex].parameters.toBle())
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (generation == nextStepGeneration) interruptNextStepSynchronization()
                }
            }
        }
    }

    private fun startNextStepRecovery() {
        if (nextStepRecoveryTask?.isActive == true) return
        nextStepRecoveryTask = scope.launch {
            isReadOnlyRecoveryActive = true
            val schedule = ResultCheckSchedule()
            try {
                while (multiStepRun?.activeOrigin == null &&
                    multiStepRun?.transition is MultiStepRunState.Transition.AwaitingContinuation
                ) {
                    if (!isConnected) {
                        try {
                            requireConnection()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            when (val next = schedule.recordFailedCheck(requiresReconnect = true)) {
                                is ResultCheckSchedule.NextCheck.Retry -> sleep(next.delay)
                                ResultCheckSchedule.NextCheck.Failed -> {
                                    phase = Phase.Failure(SessionFailure.ReadyResyncRequired)
                                    return@launch
                                }
                            }
                            continue
                        }
                    }
                    val target = connection ?: throw TransportException.NotConnected
                    try {
                        val state = readFreshState(target)
                        schedule.recordSuccessfulCheck()
                        val recovered = multiStepRun
                        if (state != GrinderSystemState.Idle || recovered == null ||
                            recovered.activeOrigin != null ||
                            recovered.transition !is MultiStepRunState.Transition.AwaitingContinuation
                        ) {
                            phase = Phase.Failure(SessionFailure.ReadyResyncRequired)
                            return@launch
                        }
                        multiStepRun = recovered.restartWait(
                            now().toEpochMilli() + stepDelay.inWholeMilliseconds,
                        )
                        phase = Phase.Idle
                        scheduleNextStepSynchronization()
                        return@launch
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        val requiresReconnect = !isConnected
                        when (val next = schedule.recordFailedCheck(requiresReconnect)) {
                            is ResultCheckSchedule.NextCheck.Retry -> {
                                val delay = if (requiresReconnect && schedule.consecutiveFailures == 1) {
                                    Duration.ZERO
                                } else {
                                    next.delay
                                }
                                if (delay > Duration.ZERO) sleep(delay)
                            }
                            ResultCheckSchedule.NextCheck.Failed -> {
                                phase = Phase.Failure(SessionFailure.ReadyResyncRequired)
                                return@launch
                            }
                        }
                    }
                }
            } finally {
                isReadOnlyRecoveryActive = false
            }
        }
    }

    private fun interruptNextStepSynchronization() {
        nextStepGeneration++
        nextStepTask?.cancel()
        nextStepTask = null
        multiStepRun = multiStepRun?.requireContinuation()
        phase = Phase.Failure(SessionFailure.ReadyResyncRequired)
    }

    private suspend fun currentContext(): RecordFactory.ConfigContext {
        val context = contextProvider()
        return if (deviceName == null) context else context.copy(grinderName = deviceName)
    }

    private fun handleDisconnect(target: Connection) {
        if (closing || connection !== target || target.didDisconnect) return
        val continuesParameterOperation = phase == Phase.Sending
        val continuesStartOperation = phase == Phase.Starting
        val continuesGrindingSession = phase is Phase.Grinding &&
            multiStepRun?.activeOrigin != SessionOrigin.physicalButton
        val resumesWaitingStep = multiStepRun?.transition is MultiStepRunState.Transition.Waiting &&
            multiStepRun?.activeOrigin == null && !continuesParameterOperation
        target.didDisconnect = true
        retainedTrackerSnapshot = target.tracker.captureSnapshot()
        target.eventsTask?.cancel()
        target.stateTask?.cancel()
        target.tracker.close()
        if (!continuesParameterOperation && !continuesStartOperation && !continuesGrindingSession) {
            parameterSyncGeneration++
        }
        diagnostics?.log(
            DiagnosticLog.Level.WARNING,
            "CONNECTION",
            "disconnected generation=${target.generation}",
        )
        isConnected = false
        systemState = null
        if (!continuesParameterOperation) {
            parameterAdjustmentInProgress = false
            shouldVerifyParametersOnIdle = false
            parameterStateTask?.cancel()
        }
        if (continuesParameterOperation && parameterAdjustmentInProgress) {
            startParameterStatePolling(parameterSyncGeneration)
        }
        nextStepGeneration++
        nextStepTask?.cancel()
        nextStepTask = null
        if (phase == Phase.CompletedWithoutRecord) {
            onDisconnect?.invoke()
            return
        }
        var preservesRun = false
        multiStepRun?.let { run ->
            if (run.hasStarted && run.transition !is MultiStepRunState.Transition.Finished) {
                preservesRun = true
                if (!continuesGrindingSession) multiStepRun = run.interruptForDisconnect()
            }
        }
        if (!preservesRun) {
            when (phase) {
                Phase.AwaitingSync, Phase.Sending, is Phase.ReadyToStart, is Phase.Failure,
                Phase.Starting, is Phase.Grinding,
                -> Unit
                Phase.Idle, Phase.CompletedWithoutRecord -> {
                    pushedParameters = null
                    preparedStep = null
                    pushedContext = null
                }
            }
        }
        physicalGrinderName = null
        if (phase is Phase.ReadyToStart ||
            continuesParameterOperation || continuesStartOperation || continuesGrindingSession
        ) {
            // Stable preparation and active operations outlive this transport generation.
        } else {
            phase = Phase.Failure(SessionFailure.GrinderNotConnected)
        }
        onDisconnect?.invoke()
        if (continuesGrindingSession) {
            scope.launch {
                try {
                    recoverGrindingResult()
                } catch (error: Exception) {
                    // Recovery exhaustion is UI state, not an uncaught child-coroutine failure.
                }
            }
        } else if (continuesStartOperation) {
            scope.launch {
                val parameters = pushedParameters ?: return@launch
                if (retainedTrackerSnapshot?.isAppStartPending == true) {
                    recoverUnknownStart(parameters)
                }
            }
        } else if (resumesWaitingStep) {
            startNextStepRecovery()
        }
    }

    private fun updateSystemState(state: GrinderSystemState) {
        systemState = state
        if (state is GrinderSystemState.Unknown && phase == Phase.Sending) {
            failParameterAdjustment(SessionFailure.ReadyStatePending, parameterSyncGeneration)
        }
        if (multiStepRun?.transition is MultiStepRunState.Transition.Waiting &&
            state != GrinderSystemState.Idle
        ) {
            interruptNextStepSynchronization()
        }
    }

    private suspend fun handle(event: SessionEvent) {
        when (event) {
            is SessionEvent.SessionStarted -> {
                val origin = event.origin.toDomain()
                if (origin == SessionOrigin.physicalButton) {
                    physicalGrinderName = deviceName ?: currentContext().grinderName
                    val run = multiStepRun
                    if (run != null && run.activeOrigin == null && phase is Phase.ReadyToStart) {
                        multiStepRun = run.markStarted(origin)
                        phase = Phase.Grinding(event.at)
                    } else if (pushedParameters != null) {
                        when (phase) {
                            Phase.AwaitingSync, Phase.Sending, is Phase.Failure -> {
                                shouldVerifyParametersOnIdle = false
                                phase = Phase.Failure(SessionFailure.ReadyResyncRequired)
                            }
                            else -> Unit
                        }
                    }
                } else {
                    multiStepRun = multiStepRun?.markStarted(origin)
                    phase = Phase.Grinding(event.at)
                }
                diagnostics?.log(
                    DiagnosticLog.Level.INFO,
                    "SESSION",
                    "sessionStarted origin=${origin.rawValue} device=${deviceName ?: "—"}",
                )
            }
            is SessionEvent.SessionCompleted -> handleSessionCompleted(event.summary.toDomain())
            is SessionEvent.ParameterAdjustmentStarted -> Unit
            is SessionEvent.ParameterAdjustmentCompleted -> {
                parameterStateTask?.cancel()
                parameterStateTask = null
                parameterAdjustmentInProgress = false
                systemState = GrinderSystemState.Idle
                if (shouldVerifyParametersOnIdle && phase == Phase.Sending) {
                    pushedParameters?.let { verifyFinalParameters(it, parameterSyncGeneration) }
                }
            }
        }
    }

    private suspend fun handleSessionCompleted(summary: SessionSummary) {
        val run = multiStepRun
        if (run != null && run.activeOrigin == summary.origin) {
            val completedRun = run.completeActiveStep(summary)
            multiStepRun = completedRun
            diagnostics?.log(
                DiagnosticLog.Level.INFO,
                "SESSION",
                "sessionCompleted origin=${summary.origin.rawValue} device=${deviceName ?: "—"} " +
                    "step=${completedRun.currentStepIndex + 1}/${completedRun.plan.steps.size}",
            )
            if (completedRun.abandonsRemaining || summary.manuallyStopped) {
                finalizeMultiStepRun(RunStatus.incomplete)
                return
            }
            if (completedRun.currentStepIndex + 1 < completedRun.plan.steps.size) {
                val waiting = completedRun.waitForNextStep(
                    now().toEpochMilli() + stepDelay.inWholeMilliseconds,
                )
                multiStepRun = waiting
                pushedParameters = waiting.plan.steps[waiting.currentStepIndex].parameters.toBle()
                phase = Phase.Idle
                scheduleNextStepSynchronization()
                return
            }
            finalizeMultiStepRun(
                if (summary.manuallyStopped) RunStatus.incomplete else RunStatus.complete,
            )
            return
        }
        if (summary.origin == SessionOrigin.physicalButton) {
            diagnostics?.log(
                DiagnosticLog.Level.INFO,
                "SESSION",
                "sessionCompleted origin=physicalButton device=${physicalGrinderName ?: "—"}",
            )
            physicalGrinderName = null
            return
        }
        val context = pushedContext ?: RecordFactory.ConfigContext.Empty
        diagnostics?.log(
            DiagnosticLog.Level.INFO,
            "SESSION",
            "sessionCompleted origin=appInitiated device=${context.grinderName ?: "—"}",
        )
        if (!recordsCurrentAppSession) {
            completedRecord = null
            pushedParameters = null
            preparedStep = null
            pushedContext = null
            showsQuickCapture = false
            phase = Phase.CompletedWithoutRecord
            return
        }
        val parameters = pushedParameters
        val sentStep = preparedStep ?: parameters?.let {
            GrindStep.fromParameters(it.toDomain(), context.referenceDoseGrams)
        }
        val record = if (parameters != null && sentStep != null) {
            RecordFactory.makeAutoRecord(summary, sentStep, context, recordsCurrentAppSession)
        } else {
            null
        }
        if (record == null) {
            completedRecord = null
            pushedParameters = null
            pushedContext = null
            phase = Phase.CompletedWithoutRecord
            return
        }
        try {
            val saved = recordSink.insert(record)
            completedRecord = saved
            pushedParameters = null
            pushedContext = null
            phase = Phase.Idle
            showsQuickCapture = true
            onQuickCapture?.invoke(saved)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            diagnostics?.log(DiagnosticLog.Level.ERROR, "SESSION", "recordSaveFailed error=${error.message}")
            completedRecord = null
            showsQuickCapture = false
            phase = Phase.CompletedWithoutRecord
            pushedParameters = null
            pushedContext = null
        }
    }

    private suspend fun finalizeMultiStepRun(status: RunStatus) {
        nextStepGeneration++
        nextStepTask?.cancel()
        nextStepTask = null
        val run = multiStepRun ?: return
        val context = pushedContext ?: RecordFactory.ConfigContext.Empty
        val shouldRecord = run.recordingEnabledAtFirstAppStart == true && !run.includesPhysicalStep
        val record = if (shouldRecord) {
            RecordFactory.makeMultiStepRecord(
                snapshots = run.outcomes,
                plannedStepCount = run.plan.steps.size,
                status = status,
                context = context,
                recordingEnabledAtFirstAppStart = true,
            )
        } else {
            null
        }
        if (record != null) {
            try {
                val saved = recordSink.insert(record)
                completedRecord = saved
                multiStepRun = null
                phase = Phase.Idle
                showsQuickCapture = true
                onQuickCapture?.invoke(saved)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                diagnostics?.log(DiagnosticLog.Level.ERROR, "SESSION", "recordSaveFailed error=${error.message}")
                finishWithoutRecord(run, status)
            }
        } else {
            finishWithoutRecord(run, status)
        }
        pushedParameters = null
        preparedStep = null
        pushedContext = null
    }

    private fun finishWithoutRecord(run: MultiStepRunState, status: RunStatus) {
        multiStepRun = run.finish(status)
        completedRecord = null
        showsQuickCapture = false
        phase = Phase.CompletedWithoutRecord
    }

    private fun GrindParameters.toDomain() = DomainGrindParameters(grind, motor, feed)
    private fun DomainGrindParameters.toBle() = GrindParameters(grind, motor, feed)

    private fun BleSessionOrigin.toDomain(): SessionOrigin = when (this) {
        BleSessionOrigin.APP_INITIATED -> SessionOrigin.appInitiated
        BleSessionOrigin.PHYSICAL_BUTTON -> SessionOrigin.physicalButton
    }

    private fun BleSessionSummary.toDomain() = SessionSummary(
        origin = origin.toDomain(),
        manuallyStopped = manuallyStopped,
        startedAt = startedAt.toEpochMilli(),
        endedAt = endedAt.toEpochMilli(),
    )

    companion object {
        fun preparationBackActionFor(phase: Phase, hasStarted: Boolean): PreparationBackAction = when (phase) {
            Phase.Starting, is Phase.Grinding, Phase.CompletedWithoutRecord -> PreparationBackAction.Hidden
            Phase.Idle -> if (hasStarted) PreparationBackAction.ConfirmAbandon else PreparationBackAction.Hidden
            Phase.AwaitingSync, Phase.Sending, is Phase.ReadyToStart, is Phase.Failure -> {
                if (hasStarted) PreparationBackAction.ConfirmAbandon else PreparationBackAction.CancelPreparation
            }
        }
    }
}
