package com.yanglinkui.bochoy.grinder.connection

import com.yanglinkui.bochoy.grinder.core.ble.DiagnosticLog
import com.yanglinkui.bochoy.grinder.core.ble.DiscoveredGrinder
import com.yanglinkui.bochoy.grinder.core.ble.GATTTransport
import com.yanglinkui.bochoy.grinder.core.ble.TransportException
import com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot
import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.session.RepositorySessionRecordSink
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/** A single attempt timeout is retryable; no overall operation-duration window is imposed. */
internal suspend fun <T> runConnectionAttempt(
    timeout: Duration,
    block: suspend CoroutineScope.() -> T,
): T = try {
    withTimeout(timeout, block)
} catch (error: TimeoutCancellationException) {
    throw TransportException.Timeout
}

data class ManagedTransport(
    val gatt: GATTTransport,
    val connect: suspend () -> Unit,
    val close: () -> Unit,
)

data class GrinderConnectionsState(
    val discoveredGrinders: List<DiscoveredGrinder> = emptyList(),
    val isScanning: Boolean = false,
    val connectingGrinderIds: Set<UUID> = emptySet(),
    val connectedGrinderIds: Set<UUID> = emptySet(),
    val activeGrinderId: UUID? = null,
    val connectionError: ConnectionError? = null,
    val quickCaptureRecord: GrindRecord? = null,
)

enum class ConnectionError { Bluetooth, Connect }

/**
 * Stable per-device session coordinators with shared, on-demand connections (ADR 0015, 0019).
 * Cold start, foregrounding, and an unexpected idle disconnect never initiate a connection.
 */
class GrinderConnectionManager(
    private val repository: GrinderConnectionRepository,
    private val preferences: GrinderConnectionPreferences,
    private val diagnostics: DiagnosticLog,
    private val scope: CoroutineScope,
    private val isDemo: Boolean,
    private val transportFactory: (Grinder) -> ManagedTransport,
    private val scanDevices: (() -> Flow<DiscoveredGrinder>)? = null,
    private val stopPlatformScan: () -> Unit = {},
    private val closeScanner: () -> Unit = {},
    private val connectionTimeout: Duration = 10.seconds,
    private val retryDelay: Duration = 3.seconds,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    private val mutableState = MutableStateFlow(GrinderConnectionsState())
    val state: StateFlow<GrinderConnectionsState> = mutableState.asStateFlow()

    private val mutableActiveCoordinator = MutableStateFlow<GrindSessionCoordinator?>(null)
    val activeCoordinator: StateFlow<GrindSessionCoordinator?> = mutableActiveCoordinator.asStateFlow()

    private val selectedProfile = MutableStateFlow<GrindProfile?>(null)
    private var hasSelectedProfile = false
    private val coordinators = mutableMapOf<UUID, GrindSessionCoordinator>()
    private val transports = mutableMapOf<UUID, ManagedTransport>()
    private val pairedGrinders = mutableMapOf<UUID, Grinder>()
    private val connectionMutex = Mutex()
    private val connectionJobs = mutableMapOf<UUID, Deferred<Result<GrindSessionCoordinator>>>()
    private val deletedGrinderIds = mutableSetOf<UUID>()
    private var quickCaptureSession: GrindSessionCoordinator? = null
    private var scanTask: Job? = null
    private var closed = false

    @Volatile
    private var currentPreferences = PreferencesSnapshot()

    init {
        scope.launch {
            repository.grinders.collect { grinders ->
                pairedGrinders.clear()
                pairedGrinders.putAll(grinders.associateBy { it.id })
                grinders.forEach { grinder ->
                    ensureCoordinator(grinder).deviceName = grinder.name
                }
                if (hasSelectedProfile) {
                    setActiveGrinder(selectedProfile.value?.grinderId?.takeIf { it in pairedGrinders })
                } else if (mutableState.value.activeGrinderId !in pairedGrinders) {
                    setActiveGrinder(grinders.firstOrNull { it.isDefault }?.id)
                }
            }
        }
        scope.launch {
            preferences.snapshot.collect { currentPreferences = it }
        }
    }

    fun selectProfile(profile: GrindProfile) {
        hasSelectedProfile = true
        selectedProfile.value = profile
        // An explicit null association never falls back to the default grinder.
        setActiveGrinder(profile.grinderId?.takeIf { it in pairedGrinders })
    }

    fun selectGrinder(id: UUID) {
        setActiveGrinder(id)
    }

    fun coordinatorFor(id: UUID): GrindSessionCoordinator? = coordinators[id]

    fun isConnected(id: UUID): Boolean = coordinators[id]?.state?.value?.isConnected == true

    fun startScan() {
        if (closed || mutableState.value.isScanning) return
        mutableState.update { it.copy(isScanning = true, connectionError = null, discoveredGrinders = emptyList()) }
        if (isDemo) {
            scanTask = scope.launch {
                delay(600.milliseconds)
                mutableState.update {
                    it.copy(
                        isScanning = false,
                        discoveredGrinders = listOf(
                            DiscoveredGrinder(
                                transportAddress = DemoSeed.DEMO_TRANSPORT_ADDRESS,
                                name = DemoSeed.GRINDER_NAME,
                                rssi = -42,
                            ),
                        ),
                    )
                }
            }
            return
        }
        val scan = scanDevices ?: run {
            mutableState.update { it.copy(isScanning = false, connectionError = ConnectionError.Bluetooth) }
            return
        }
        scanTask = scope.launch {
            try {
                scan().collect { device ->
                    mutableState.update { current ->
                        if (current.discoveredGrinders.any { it.transportAddress == device.transportAddress }) {
                            current
                        } else {
                            current.copy(discoveredGrinders = current.discoveredGrinders + device)
                        }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                diagnostics.log(DiagnosticLog.Level.ERROR, "SCAN", "scanFailed error=${error.message}")
                mutableState.update { it.copy(connectionError = ConnectionError.Bluetooth) }
            } finally {
                mutableState.update { it.copy(isScanning = false) }
            }
        }
    }

    fun stopScan() {
        scanTask?.cancel()
        scanTask = null
        stopPlatformScan()
        mutableState.update { it.copy(isScanning = false) }
    }

    suspend fun pairOnboarding(device: DiscoveredGrinder, name: String): Grinder =
        connectDiscovered(device, name)

    suspend fun connect(device: DiscoveredGrinder): Grinder =
        connectDiscovered(device, device.name)

    private suspend fun connectDiscovered(device: DiscoveredGrinder, requestedName: String): Grinder {
        stopScan()
        val existing = repository.getGrinderByTransportAddress(device.transportAddress)
        val candidate = existing ?: Grinder(
            transportAddress = device.transportAddress,
            name = requestedName,
        )
        ensureConnected(candidate)
        val registered = if (existing == null) {
            repository.registerGrinder(candidate.transportAddress, requestedName, candidate.id)
        } else {
            existing
        }
        val coordinator = ensureCoordinator(registered)
        coordinator.deviceName = registered.name
        pairedGrinders[registered.id] = registered
        if (!hasSelectedProfile) selectGrinder(registered.id)
        return registered
    }

    suspend fun connectGrinder(id: UUID) {
        ensureConnected(id)
    }

    /** Explicit settings retry. There is no background reconnect task behind this action. */
    suspend fun retryManually(id: UUID) = connectGrinder(id)

    private suspend fun ensureConnected(id: UUID): GrindSessionCoordinator {
        val grinder = pairedGrinders[id] ?: repository.getGrinder(id) ?: throw TransportException.DeviceNotFound
        return ensureConnected(grinder)
    }

    private suspend fun ensureConnected(grinder: Grinder): GrindSessionCoordinator {
        if (closed || grinder.id in deletedGrinderIds) throw TransportException.NotConnected
        val coordinator = ensureCoordinator(grinder)
        if (coordinator.state.value.isConnected) return coordinator
        lateinit var job: Deferred<Result<GrindSessionCoordinator>>
        val sharedJob = connectionMutex.withLock {
            if (closed || grinder.id in deletedGrinderIds) throw TransportException.NotConnected
            connectionJobs[grinder.id]?.let { return@withLock it }
            job = scope.async(start = CoroutineStart.LAZY) {
                try {
                    try {
                        Result.success(connectWithTwoAttempts(grinder, coordinator))
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Result.failure(error)
                    }
                } finally {
                    connectionMutex.withLock {
                        if (connectionJobs[grinder.id] === job) connectionJobs.remove(grinder.id)
                    }
                    mutableState.update { it.copy(connectingGrinderIds = it.connectingGrinderIds - grinder.id) }
                }
            }.also { connectionJobs[grinder.id] = it }
            job
        }
        sharedJob.start()
        return sharedJob.await().getOrThrow()
    }

    private suspend fun connectWithTwoAttempts(
        grinder: Grinder,
        coordinator: GrindSessionCoordinator,
    ): GrindSessionCoordinator {
        mutableState.update {
            it.copy(
                connectingGrinderIds = it.connectingGrinderIds + grinder.id,
                connectionError = null,
            )
        }
        var lastError: Exception? = null
        repeat(2) { attempt ->
            currentCoroutineContext().ensureActive()
            if (closed || grinder.id in deletedGrinderIds) throw TransportException.NotConnected
            if (coordinator.state.value.isConnected) return coordinator
            var managed: ManagedTransport? = null
            try {
                managed = transportFactory(grinder)
                runConnectionAttempt(connectionTimeout) {
                    managed!!.connect()
                }
                runConnectionAttempt(connectionTimeout) {
                    coordinator.attach(managed!!.gatt)
                }
                connectionMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    if (closed || grinder.id in deletedGrinderIds) throw TransportException.NotConnected
                    transports[grinder.id]?.close()
                    transports[grinder.id] = managed!!
                    pairedGrinders[grinder.id] = grinder
                    mutableState.update {
                        it.copy(
                            connectedGrinderIds = it.connectedGrinderIds + grinder.id,
                            connectionError = null,
                        )
                    }
                }
                diagnostics.log(
                    DiagnosticLog.Level.INFO,
                    "CONNECTION",
                    "connected id=${grinder.id} attempt=${attempt + 1}",
                )
                return coordinator
            } catch (error: CancellationException) {
                managed?.close()
                throw error
            } catch (error: Exception) {
                lastError = error
                managed?.close()
                transports.remove(grinder.id)?.close()
                mutableState.update { it.copy(connectedGrinderIds = it.connectedGrinderIds - grinder.id) }
                diagnostics.log(
                    DiagnosticLog.Level.ERROR,
                    "CONNECTION",
                    "connectionFailed id=${grinder.id} attempt=${attempt + 1} error=${error.message}",
                )
                if (attempt == 0) sleep(retryDelay)
            }
        }
        mutableState.update { it.copy(connectionError = ConnectionError.Connect) }
        throw lastError ?: TransportException.NotConnected
    }

    private fun ensureCoordinator(grinder: Grinder): GrindSessionCoordinator =
        coordinators.getOrPut(grinder.id) {
            GrindSessionCoordinator(
                recordSink = RepositorySessionRecordSink(repository),
                contextProvider = {
                    val profile = selectedProfile.value?.takeIf { it.grinderId == grinder.id }
                    if (profile == null) {
                        RecordFactory.ConfigContext.Empty.copy(grinderName = grinder.name)
                    } else {
                        repository.buildConfigContext(profile, grinderName = grinder.name)
                    }
                },
                isAppControlDisabled = { currentPreferences.appControlDisabled },
                isRecordingEnabled = { currentPreferences.recordingEnabled },
                ensureConnection = { ensureConnected(grinder) },
                diagnostics = diagnostics,
                scope = scope,
            ).also { coordinator ->
                coordinator.deviceName = grinder.name
                observeSession(grinder.id, coordinator)
            }
        }

    private fun observeSession(id: UUID, session: GrindSessionCoordinator) {
        session.onQuickCapture = { record ->
            if (quickCaptureSession == null) {
                quickCaptureSession = session
                mutableState.update { it.copy(quickCaptureRecord = record) }
            }
        }
        session.onDisconnect = callback@{
            if (coordinators[id] !== session) return@callback
            transports.remove(id)?.close()
            mutableState.update { it.copy(connectedGrinderIds = it.connectedGrinderIds - id) }
        }
    }

    fun dismissQuickCapture() {
        quickCaptureSession?.dismissQuickCapture()
        quickCaptureSession = null
        val next = coordinators.values.firstOrNull { it.state.value.showsQuickCapture }
        quickCaptureSession = next
        mutableState.update { it.copy(quickCaptureRecord = next?.state?.value?.completedRecord) }
    }

    fun disconnectGrinder(id: UUID) {
        diagnostics.log(DiagnosticLog.Level.INFO, "CONNECTION", "manualDisconnect id=$id")
        connectionJobs.remove(id)?.cancel()
        transports.remove(id)?.close()
        coordinators[id]?.detach()
        mutableState.update { it.copy(connectedGrinderIds = it.connectedGrinderIds - id) }
    }

    suspend fun unpairGrinder(
        grinder: Grinder,
        transferProfilesTo: UUID? = null,
        replacementDefault: UUID? = null,
    ) {
        val id = grinder.id
        val coordinator = coordinators[id]
        check(coordinator?.hasActiveOperation != true) { "An active grinder operation cannot be deleted" }
        val pending = connectionMutex.withLock {
            deletedGrinderIds += id
            connectionJobs.remove(id)
        }
        pending?.cancel()
        transports.remove(id)?.close()
        coordinator?.detach()
        mutableState.update { it.copy(connectedGrinderIds = it.connectedGrinderIds - id) }
        try {
            repository.deleteGrinder(id, transferProfilesTo, replacementDefault)
        } catch (error: Exception) {
            deletedGrinderIds -= id
            throw error
        }
        coordinators.remove(id)?.close()
        pairedGrinders.remove(id)
        if (hasSelectedProfile) {
            setActiveGrinder(selectedProfile.value?.grinderId?.takeIf { it in pairedGrinders })
        } else if (mutableState.value.activeGrinderId == id) {
            setActiveGrinder(repository.getDefaultGrinder()?.id)
        }
    }

    suspend fun renameGrinder(grinder: Grinder, name: String): Grinder {
        val renamed = repository.renameGrinder(grinder.id, name)
        pairedGrinders[renamed.id] = renamed
        coordinators[renamed.id]?.deviceName = renamed.name
        return renamed
    }

    fun setForeground(active: Boolean) {
        if (!active) {
            stopScan()
            return
        }
        // Only a coordinator with an operation awaiting read-only recovery may opt into reconnecting.
        coordinators.values.forEach { it.onForeground() }
    }

    fun clearConnectionError() {
        mutableState.update { it.copy(connectionError = null) }
    }

    private fun setActiveGrinder(id: UUID?) {
        mutableState.update { it.copy(activeGrinderId = id) }
        mutableActiveCoordinator.value = id?.let { coordinators[it] }
    }

    fun close() {
        if (closed) return
        closed = true
        stopScan()
        connectionJobs.values.forEach { it.cancel() }
        connectionJobs.clear()
        coordinators.values.forEach { it.close() }
        transports.values.forEach { it.close() }
        coordinators.clear()
        transports.clear()
        closeScanner()
    }
}
