package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import java.time.Instant
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** Origin of a real grinding session (ADR 0007). Only [APP_INITIATED] sessions auto-record. */
enum class SessionOrigin {
    APP_INITIATED,
    PHYSICAL_BUTTON,
}

data class SessionSummary(
    val origin: SessionOrigin,
    val manuallyStopped: Boolean,
    val startedAt: Instant,
    val endedAt: Instant,
)

sealed interface SessionEvent {
    data class SessionStarted(val origin: SessionOrigin, val at: Instant) : SessionEvent
    data class SessionCompleted(val summary: SessionSummary) : SessionEvent
    data class ParameterAdjustmentStarted(val at: Instant) : SessionEvent
    data class ParameterAdjustmentCompleted(val at: Instant) : SessionEvent
}

data class SessionTrackerSnapshot(
    val latestState: GrinderSystemState? = null,
    val activeOrigin: SessionOrigin? = null,
    val sessionStartedAt: Instant? = null,
    val isParameterAdjustmentInProgress: Boolean = false,
    val isParameterAdjustmentRunning: Boolean = false,
    val isAppStartPending: Boolean = false,
    val isManualStopRequested: Boolean = false,
    val suppressRunningUntilIdle: Boolean = false,
    val isClosed: Boolean = false,
)

/**
 * Classifies `SYS_STATE` transitions into burr adjustment vs. App-initiated vs. physical sessions
 * (DECISIONS.md §3–4, ADR 0007, 0009, 0014).
 *
 * Safety rules:
 * - GATT write responses alone never prove start or stop; only real `SYS_STATE` transitions do.
 * - `SYS_STATE=1` during a registered `BOOT_SIGN=5` adjustment context is a burr adjustment, not a grind.
 * - Adjustment context persists until real idle (notification or active read) or explicit cancellation.
 * - Undefined raw states are published as [GrinderSystemState.Unknown] and never end a session/adjustment.
 * - Wrong-length notifications are dropped and logged as warnings.
 * - Duplicate grinding notifications emit at most one [SessionEvent.SessionStarted].
 */
class SessionTracker(
    private val transport: GATTTransport,
    private val now: () -> Instant = { Instant.now() },
    private val diagnostics: DiagnosticLog? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {

    private data class ActiveSession(val origin: SessionOrigin, val startedAt: Instant)

    private val lock = ReentrantLock()
    private val eventsBroadcaster = Broadcaster<SessionEvent>()
    private val statesBroadcaster = Broadcaster<GrinderSystemState>()
    private val snapshotFlow = MutableStateFlow(SessionTrackerSnapshot())

    private var activeSession: ActiveSession? = null
    private var pendingAppStart = false
    private var parameterAdjustmentInProgress = false
    private var parameterAdjustmentStarted = false
    private var suppressRunningUntilIdle = false
    private var manualStopRequested = false
    private var listeningJob: Job? = null

    val events: Flow<SessionEvent> = eventsBroadcaster.asFlow()
    val systemStates: Flow<GrinderSystemState> = statesBroadcaster.asFlow()
    val snapshot: StateFlow<SessionTrackerSnapshot> = snapshotFlow.asStateFlow()

    /**
     * Starts collecting transport notifications and suspends until the subscription is active so
     * notifications emitted immediately afterwards cannot be lost. When the transport notification
     * stream ends (disconnect/reset), tracker flows finish without fabricating a session completion.
     */
    suspend fun start() {
        val notificationFlow = transport.notifications
        val subscribed = CompletableDeferred<Unit>()
        val subscribable = notificationFlow as? SubscribableFlow<GATTNotification>
        subscribable?.setOnSubscribed { subscribed.complete(Unit) }

        val job = scope.launch {
            try {
                notificationFlow.collect { notification -> handleNotification(notification) }
            } finally {
                handleStreamClosed()
            }
        }
        listeningJob = job
        if (subscribable != null) {
            subscribed.await()
        } else {
            yield()
        }
    }

    /** Captures only connection-independent classification state; freshness begins empty on reconnect. */
    fun captureSnapshot(): SessionTrackerSnapshot = lock.withLock {
        snapshotFlow.value.copy(latestState = null, isClosed = false)
    }

    fun restoreSnapshot(snapshot: SessionTrackerSnapshot) {
        lock.withLock {
            activeSession = if (snapshot.activeOrigin != null && snapshot.sessionStartedAt != null) {
                ActiveSession(snapshot.activeOrigin, snapshot.sessionStartedAt)
            } else {
                null
            }
            pendingAppStart = snapshot.isAppStartPending
            parameterAdjustmentInProgress = snapshot.isParameterAdjustmentInProgress
            parameterAdjustmentStarted = snapshot.isParameterAdjustmentRunning
            suppressRunningUntilIdle = snapshot.suppressRunningUntilIdle
            manualStopRequested = snapshot.isManualStopRequested
            snapshotFlow.value = snapshot.copy(latestState = null, isClosed = false)
        }
    }

    /** Registers App start intent before writing `BOOT_SIGN=3` (notifications may precede write response). */
    fun markAppInitiatedStart() {
        lock.withLock {
            suppressRunningUntilIdle = false
            pendingAppStart = true
            publishSnapshotLocked()
        }
    }

    /** Revokes App start intent when the start command fails or is rejected by the idle precheck. */
    fun cancelAppInitiatedStart() {
        lock.withLock {
            pendingAppStart = false
            publishSnapshotLocked()
        }
    }

    /** Registers burr adjustment context before `BOOT_SIGN=5` is written. */
    fun markParameterAdjustment() {
        lock.withLock {
            parameterAdjustmentInProgress = true
            parameterAdjustmentStarted = false
            publishSnapshotLocked()
        }
    }

    /** Ends an in-flight burr adjustment after an active `SYS_STATE` read confirmed idle. */
    fun completeParameterAdjustmentFromActiveRead(): Boolean = lock.withLock {
        if (!parameterAdjustmentInProgress) return false
        suppressRunningUntilIdle = false
        parameterAdjustmentInProgress = false
        parameterAdjustmentStarted = false
        eventsBroadcaster.yield(SessionEvent.ParameterAdjustmentCompleted(now()))
        publishSnapshotLocked()
        true
    }

    /** Cancels adjustment context on failure/cancel without fabricating a completion event. */
    fun cancelParameterAdjustment(): Boolean = lock.withLock {
        if (!parameterAdjustmentInProgress) return false
        suppressRunningUntilIdle = parameterAdjustmentStarted
        parameterAdjustmentInProgress = false
        parameterAdjustmentStarted = false
        publishSnapshotLocked()
        true
    }

    /** Marks that the user requested stop in the App; the next idle completion carries the flag. */
    fun markManualStopRequested() {
        lock.withLock {
            manualStopRequested = true
            publishSnapshotLocked()
        }
    }

    /**
     * Feeds a freshly active-read `SYS_STATE` through the same classifier as notifications, so a lost
     * idle or grinding notification during 300 ms adjustment polling still transitions correctly.
     */
    fun handleActiveSystemStateRead(state: GrinderSystemState) {
        diagnostics?.logSync(
            DiagnosticLog.Level.DEBUG,
            "SYS_STATE",
            "active read state=$state raw=${state.rawValue}",
        )
        applyState(state, publishState = false)
    }

    /** Stops listening and completes all event/state collectors without inventing a session completion. */
    fun close() {
        listeningJob?.cancel()
        listeningJob = null
        lock.withLock {
            snapshotFlow.update { it.copy(isClosed = true) }
        }
        eventsBroadcaster.finish()
        statesBroadcaster.finish()
        scope.cancel()
    }

    private fun handleStreamClosed() {
        lock.withLock {
            snapshotFlow.update { it.copy(isClosed = true) }
        }
        eventsBroadcaster.finish()
        statesBroadcaster.finish()
    }

    private fun handleNotification(notification: GATTNotification) {
        diagnostics?.logSync(
            DiagnosticLog.Level.DEBUG,
            "GATT_NOTIFICATION",
            "received characteristic=${notification.characteristic.name} " +
                "uuid=${notification.characteristic.uuid} bytes=${BleDiagnosticFormat.hex(notification.data)}",
        )
        if (notification.characteristic != Characteristic.SYSTEM_STATE) return
        val state = GrinderSystemState.fromBytes(notification.data)
        if (state == null) {
            diagnostics?.logSync(
                DiagnosticLog.Level.WARNING,
                "SYS_STATE",
                "Discarded invalid ${notification.data.size}-byte payload",
            )
            return
        }
        applyState(state)
    }

    private fun applyState(state: GrinderSystemState, publishState: Boolean = true) {
        lock.withLock {
            if (snapshotFlow.value.isClosed) return
            snapshotFlow.update { it.copy(latestState = state) }
            if (publishState) statesBroadcaster.yield(state)
            when (state) {
                GrinderSystemState.Grinding -> {
                    if (parameterAdjustmentInProgress) {
                        if (!parameterAdjustmentStarted) {
                            parameterAdjustmentStarted = true
                            eventsBroadcaster.yield(SessionEvent.ParameterAdjustmentStarted(now()))
                        }
                        publishSnapshotLocked()
                        return
                    }
                    if (suppressRunningUntilIdle) {
                        publishSnapshotLocked()
                        return
                    }
                    if (activeSession != null) return
                    val origin = if (pendingAppStart) SessionOrigin.APP_INITIATED else SessionOrigin.PHYSICAL_BUTTON
                    pendingAppStart = false
                    val startedAt = now()
                    activeSession = ActiveSession(origin, startedAt)
                    eventsBroadcaster.yield(SessionEvent.SessionStarted(origin, startedAt))
                }
                GrinderSystemState.Idle -> {
                    suppressRunningUntilIdle = false
                    pendingAppStart = false
                    if (parameterAdjustmentInProgress) {
                        parameterAdjustmentInProgress = false
                        parameterAdjustmentStarted = false
                        eventsBroadcaster.yield(SessionEvent.ParameterAdjustmentCompleted(now()))
                        publishSnapshotLocked()
                        return
                    }
                    val session = activeSession
                    if (session != null) {
                        val summary = SessionSummary(
                            origin = session.origin,
                            manuallyStopped = manualStopRequested,
                            startedAt = session.startedAt,
                            endedAt = now(),
                        )
                        activeSession = null
                        manualStopRequested = false
                        eventsBroadcaster.yield(SessionEvent.SessionCompleted(summary))
                    }
                }
                is GrinderSystemState.Unknown -> {
                    // Never treat undefined raw states as idle (PROTOCOL.md §6.1, §10.5).
                }
            }
            publishSnapshotLocked()
        }
    }

    private fun publishSnapshotLocked() {
        val session = activeSession
        snapshotFlow.update {
            it.copy(
                activeOrigin = session?.origin,
                sessionStartedAt = session?.startedAt,
                isParameterAdjustmentInProgress = parameterAdjustmentInProgress,
                isParameterAdjustmentRunning = parameterAdjustmentStarted,
                isAppStartPending = pendingAppStart,
                isManualStopRequested = manualStopRequested,
                suppressRunningUntilIdle = suppressRunningUntilIdle,
            )
        }
    }
}
