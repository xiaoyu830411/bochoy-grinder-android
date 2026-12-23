package com.yanglinkui.bochoy.grinder.core.ble

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeout

/**
 * Native Android BLE transport ([BluetoothLeScanner] + [BluetoothGatt]) for API 26..36.
 *
 * Behavior mirrors the iOS `CoreBluetoothTransport` (PROTOCOL.md §2, DECISIONS.md §4):
 * - Scans without a service-UUID filter (CRYSTAL advertisements omit it) and matches the
 *   `CRYSTAL-` local-name prefix from the advertisement/scan-response or cached device name.
 *   Devices are deduplicated by uppercase Bluetooth MAC address ([DiscoveredGrinder.transportAddress]).
 * - [connect] stops any active scan, connects with `autoConnect = false` and `TRANSPORT_LE`, discovers
 *   services, and requires the CRYSTAL service plus `SYS_STATE`; optional characteristics are mapped
 *   independently and logged when absent. The whole connect + discovery + validation phase is bounded
 *   by [connectTimeout] (default 10 s, leaving room for the app-level 10 s phase / 30 s retry window).
 * - Every read, write, and CCC descriptor write passes through [GATTRequestRouter]: one outstanding
 *   GATT operation at a time, FIFO queuing, 5 s per-operation timeout, and connection-generation guards
 *   against stale binder callbacks.
 * - Supports both API 33+ value/status-code GATT APIs and pre-33 property-based GATT APIs.
 * - Runtime permissions (`BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` on API 31+, location on API 26..30)
 *   are checked before every entry point, and [SecurityException] is never swallowed or bypassed.
 * - Performs no automatic writes, subscriptions, starts, stops, or reconnects.
 *
 * Lifecycle: one instance represents one grinder connection lifecycle (matching iOS). Once disconnected
 * or [close]d, its notification stream finishes and all pending/future GATT calls fail; create a new
 * instance to reconnect.
 */
class AndroidGattTransport(
    context: Context,
    diagnostics: DiagnosticLog? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val connectTimeout: Duration = DEFAULT_CONNECT_TIMEOUT,
    operationTimeout: Duration = GATTRequestRouter.DEFAULT_OPERATION_TIMEOUT,
) : GATTTransport {

    private val appContext: Context = context.applicationContext ?: context
    private val transportScope = CoroutineScope(
        scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]),
    )
    private val logger = AndroidBluetoothDiagnostics(diagnostics)
    private val broadcaster = Broadcaster<GATTNotification>()
    private val router = GATTRequestRouter(
        scope = transportScope,
        operationTimeout = operationTimeout,
        onNotification = { characteristic, data ->
            broadcaster.yield(GATTNotification(characteristic, data))
        },
        onStaleCallback = { message -> logger.staleCallback(message) },
    )

    private val lock = Any()
    private val bluetoothManager: BluetoothManager? =
        appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private var gatt: BluetoothGatt? = null
    private var connectedAddress: String? = null
    private var generation: Long = 0L
    private var closed: Boolean = false
    private val characteristics = mutableMapOf<Characteristic, BluetoothGattCharacteristic>()

    private var connectDeferred: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private var servicesDeferred: kotlinx.coroutines.CompletableDeferred<List<BluetoothGattService>>? = null
    private var activeScan: ActiveScan? = null

    private val connectionStateFlow = MutableStateFlow(ConnectionState.IDLE)

    /** Current connection phase (observable by the app coordinator). */
    val connectionState: StateFlow<ConnectionState> = connectionStateFlow.asStateFlow()

    /** `true` only after link-up, CRYSTAL service discovery, and required-characteristic validation. */
    val isConnected: Boolean
        get() = connectionStateFlow.value == ConnectionState.CONNECTED

    override val notifications: SubscribableFlow<GATTNotification> = broadcaster.asFlow()

    // region GATTTransport

    override suspend fun writeWithResponse(data: ByteArray, to: Characteristic) {
        require(data.size == CRYSTAL_VALUE_SIZE) {
            "CRYSTAL GATT writes must be exactly $CRYSTAL_VALUE_SIZE bytes, got ${data.size}"
        }
        val (targetGatt, cb, gen) = connection(to)
        router.executeWrite(to, gen) {
            writeCharacteristicCompat(targetGatt, cb, data)
        }
    }

    override suspend fun read(characteristic: Characteristic): ByteArray {
        val (targetGatt, cb, gen) = connection(characteristic)
        return router.executeRead(characteristic, gen) {
            readCharacteristicCompat(targetGatt, cb)
        }
    }

    override suspend fun setNotify(enabled: Boolean, forCharacteristic: Characteristic) {
        val (targetGatt, cb, gen) = connection(forCharacteristic)
        router.executeDescriptorWrite(forCharacteristic, gen) {
            setNotifyCompat(targetGatt, cb, enabled)
        }
    }

    // endregion

    // region Scanning

    /**
     * Starts an unfiltered BLE scan and emits deduplicated [DiscoveredGrinder]s matching `CRYSTAL-`.
     * Cancelling the returned [Flow] (or calling [stopScan]) stops the platform scanner and completes
     * the stream. Permission, radio-off, and platform scan failures terminate the flow with a
     * [TransportException].
     */
    fun scanDevices(): Flow<DiscoveredGrinder> = callbackFlow {
        ensureBluetoothReady("scan", AndroidBluetoothPermissions.scanPermissions())
        val scanner = adapter?.bluetoothLeScanner
            ?: throw TransportException.BluetoothUnavailable

        val seenAddresses = mutableSetOf<String>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleScanResult(result, seenAddresses)
            }

            override fun onBatchScanResults(results: List<ScanResult>) {
                for (result in results) {
                    handleScanResult(result, seenAddresses)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                val error = TransportException.ScanFailed(errorCode)
                logger.scanFailed(error)
                synchronized(lock) {
                    if (activeScan?.callback === this) activeScan = null
                }
                close(error)
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        val previous: ActiveScan?
        synchronized(lock) {
            if (closed) throw TransportException.Disconnected
            previous = activeScan
            activeScan = ActiveScan(scanner, callback, this)
        }
        previous?.let { stopPlatformScan(it, logStop = false) }

        logger.scanStarted()
        try {
            bluetoothCall("scan") {
                // No ScanFilter: CRYSTAL advertisements do not carry the 128-bit service UUID (PROTOCOL.md §2).
                scanner.startScan(null, settings, callback)
            }
        } catch (error: Throwable) {
            synchronized(lock) {
                if (activeScan?.callback === callback) activeScan = null
            }
            logger.scanFailed(error)
            close(error)
            return@callbackFlow
        }

        awaitClose {
            stopScan(callback)
        }
    }.buffer(Channel.UNLIMITED)

    /** Stops the active platform scan (if any) and completes the [scanDevices] stream. */
    fun stopScan() {
        stopScan(expectedCallback = null)
    }

    private fun handleScanResult(result: ScanResult, seenAddresses: MutableSet<String>) {
        val device = result.device ?: return
        val scanRecordName = result.scanRecord?.deviceName
        val cachedDeviceName = runCatching { device.name }.getOrNull()
        val rawAddress = runCatching { device.address }.getOrNull()
        logger.rawDiscovered(rawAddress ?: "unknown", scanRecordName ?: cachedDeviceName, result.rssi)
        val name = AndroidScanFilter.matchCrystalName(
            scanRecordName = scanRecordName,
            cachedDeviceName = cachedDeviceName,
        ) ?: return
        val address = AndroidScanFilter.normalizeAddress(rawAddress ?: return)
        if (!seenAddresses.add(address)) return
        logger.discovered(address, name, result.rssi)
        val scan = synchronized(lock) { activeScan }
        scan?.producer?.trySend(DiscoveredGrinder(transportAddress = address, name = name, rssi = result.rssi))
    }

    private fun stopScan(expectedCallback: ScanCallback?) {
        val scan = synchronized(lock) {
            val current = activeScan ?: return
            if (expectedCallback != null && current.callback !== expectedCallback) return
            activeScan = null
            current
        }
        stopPlatformScan(scan, logStop = true)
    }

    private fun stopPlatformScan(scan: ActiveScan, logStop: Boolean) {
        runCatching {
            bluetoothCall("stopScan") { scan.scanner.stopScan(scan.callback) }
        }
        scan.producer.close()
        if (logStop) logger.scanStopped()
    }

    // endregion

    // region Connection & service validation

    /**
     * Connects to [address] (Bluetooth MAC), discovers GATT services, and validates the CRYSTAL
     * service and required `SYS_STATE` characteristic.
     *
     * Does not subscribe or write: call [GrinderController.initialize] after this returns.
     * Throws [TransportException.Timeout] if the connection phase exceeds [connectTimeout].
     */
    suspend fun connect(address: String) {
        stopScan()
        val normalized = AndroidScanFilter.normalizeAddress(address)
        logger.connectStarted(normalized)
        try {
            ensureNotClosed()
            ensureBluetoothReady("connect", AndroidBluetoothPermissions.connectPermissions())
            if (!BluetoothAdapter.checkBluetoothAddress(normalized)) {
                throw TransportException.DeviceNotFound
            }
            val device = bluetoothCall("connect") {
                try {
                    adapter?.getRemoteDevice(normalized)
                } catch (_: IllegalArgumentException) {
                    null
                }
            } ?: throw TransportException.DeviceNotFound

            val gen = router.beginGeneration()
            val connected = kotlinx.coroutines.CompletableDeferred<Unit>()
            synchronized(lock) {
                if (closed) throw TransportException.Disconnected
                generation = gen
                connectedAddress = normalized
                connectDeferred = connected
                connectionStateFlow.value = ConnectionState.CONNECTING
            }

            val newGatt = bluetoothCall("connect") {
                device.connectGatt(appContext, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            }
            synchronized(lock) {
                if (closed || generation != gen) {
                    runCatching { newGatt.close() }
                    throw TransportException.Disconnected
                }
                gatt = newGatt
            }

            try {
                withTimeout(connectTimeout) {
                    connected.await()
                    discoverAndValidateServices(newGatt, normalized, gen)
                }
            } catch (timeout: TimeoutCancellationException) {
                throw TransportException.Timeout
            }
        } catch (cancellation: CancellationException) {
            disconnect()
            throw cancellation
        } catch (error: Throwable) {
            logger.connectFailed(normalized, error)
            disconnect()
            throw error
        }
    }

    private suspend fun discoverAndValidateServices(
        targetGatt: BluetoothGatt,
        address: String,
        gen: Long,
    ) {
        val discovered = kotlinx.coroutines.CompletableDeferred<List<BluetoothGattService>>()
        synchronized(lock) {
            if (closed || generation != gen) throw TransportException.Disconnected
            connectionStateFlow.value = ConnectionState.DISCOVERING_SERVICES
            servicesDeferred = discovered
        }
        logger.servicesStarted(address)
        val started = bluetoothCall("discoverServices") { targetGatt.discoverServices() }
        if (!started) {
            val error = TransportException.OperationFailed("discoverServices", STATUS_CALL_REJECTED)
            logger.servicesFinished(address, emptyList(), error)
            throw error
        }

        val services = discovered.await()
        val serviceUuids = services.map { it.uuid.toString() }
        logger.servicesFinished(address, serviceUuids, null)
        if (!CrystalDiscovery.hasCrystalService(serviceUuids)) {
            logger.validationFailed(
                address,
                "missing service=${CrystalGATT.SERVICE_UUID} discovered=${serviceUuids.joinToString(",")}",
            )
            throw TransportException.MissingCrystalService
        }

        val crystalService = services.first { it.uuid == CrystalGATT.SERVICE_UUID_OBJ }
        val discoveredCharacteristics = crystalService.characteristics.orEmpty()
        val characteristicUuids = discoveredCharacteristics.map { it.uuid.toString() }
        logger.characteristicsFinished(address, characteristicUuids, null)

        val missing = CrystalDiscovery.missingRequiredCharacteristics(characteristicUuids)
        if (missing.isNotEmpty()) {
            val first = missing.first()
            logger.validationFailed(address, "missing required characteristic=${first.uuid}")
            throw TransportException.MissingCharacteristic(first.uuid)
        }

        val mapped = mutableMapOf<Characteristic, BluetoothGattCharacteristic>()
        for (characteristic in Characteristic.entries) {
            val match = discoveredCharacteristics.firstOrNull { it.uuid == characteristic.toUuid() }
            if (match == null) {
                logger.optionalCharacteristicMissing(address, characteristic)
            } else {
                mapped[characteristic] = match
            }
        }

        synchronized(lock) {
            if (closed || generation != gen) throw TransportException.Disconnected
            characteristics.clear()
            characteristics.putAll(mapped)
            servicesDeferred = null
            connectionStateFlow.value = ConnectionState.CONNECTED
        }
        logger.connectSucceeded(address)
    }

    /** User-initiated disconnect: stops pending work, finishes notifications, and closes the GATT client. */
    fun disconnect() {
        val (currentGatt, address, pendingConnect, pendingServices) = synchronized(lock) {
            val snapshot = DisconnectSnapshot(gatt, connectedAddress, connectDeferred, servicesDeferred)
            closed = true
            gatt = null
            connectDeferred = null
            servicesDeferred = null
            characteristics.clear()
            if (snapshot.gatt != null || snapshot.address != null) {
                connectionStateFlow.value = ConnectionState.DISCONNECTED
            }
            snapshot
        }
        logger.disconnectRequested(address)
        pendingConnect?.completeExceptionally(TransportException.Disconnected)
        pendingServices?.completeExceptionally(TransportException.Disconnected)
        router.close(TransportException.Disconnected)
        broadcaster.finish()
        if (currentGatt != null) {
            runCatching { currentGatt.disconnect() }
            runCatching { currentGatt.close() }
        }
    }

    /** Stops scanning, disconnects, and cancels internal router/timeout coroutines. */
    fun close() {
        stopScan()
        disconnect()
        transportScope.cancel()
    }

    // endregion

    // region BluetoothGattCallback

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(callbackGatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    val pending = synchronized(lock) {
                        if (callbackGatt !== gatt) return
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            connectionStateFlow.value = ConnectionState.DISCONNECTED
                        } else {
                            connectionStateFlow.value = ConnectionState.DISCOVERING_SERVICES
                        }
                        connectDeferred.also { connectDeferred = null }
                    }
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        pending?.complete(Unit)
                    } else {
                        pending?.completeExceptionally(
                            TransportException.OperationFailed("connect", status)
                        )
                    }
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    val snapshot = synchronized(lock) {
                        if (callbackGatt !== gatt) return
                        val current = DisconnectSnapshot(gatt, connectedAddress, connectDeferred, servicesDeferred)
                        closed = true
                        gatt = null
                        connectDeferred = null
                        servicesDeferred = null
                        characteristics.clear()
                        connectionStateFlow.value = ConnectionState.DISCONNECTED
                        current
                    }
                    val error = if (status != BluetoothGatt.GATT_SUCCESS) {
                        TransportException.OperationFailed("disconnected", status)
                    } else {
                        null
                    }
                    logger.disconnected(snapshot.address ?: "unknown", error)
                    snapshot.pendingConnect?.completeExceptionally(TransportException.Disconnected)
                    snapshot.pendingServices?.completeExceptionally(TransportException.Disconnected)
                    router.close(TransportException.Disconnected)
                    broadcaster.finish()
                    runCatching { callbackGatt.close() }
                }
            }
        }

        override fun onServicesDiscovered(callbackGatt: BluetoothGatt, status: Int) {
            synchronized(lock) {
                if (callbackGatt !== gatt) return
                val error = statusError("discoverServices", status)
                val services = callbackGatt.services.orEmpty()
                logger.servicesFinished(
                    connectedAddress ?: "unknown",
                    services.map { it.uuid.toString() },
                    error,
                )
                val deferred = servicesDeferred.also { servicesDeferred = null }
                if (error != null) {
                    deferred?.completeExceptionally(error)
                } else {
                    deferred?.complete(services)
                }
            }
        }

        override fun onCharacteristicRead(
            callbackGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            routeRead(callbackGatt, characteristic, value, status)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            callbackGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            val data = if (status == BluetoothGatt.GATT_SUCCESS) characteristic.value else null
            routeRead(callbackGatt, characteristic, data, status)
        }

        override fun onCharacteristicWrite(
            callbackGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (callbackGatt !== gatt) return
            val key = Characteristic.fromUuid(characteristic.uuid.toString()) ?: return
            val error = statusError("write", status)
            logger.gattCallback("write", key, characteristic.valueSafe(), error)
            router.handleCharacteristicWrite(key, error, generation)
        }

        override fun onDescriptorWrite(
            callbackGatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            if (callbackGatt !== gatt) return
            val parent = descriptor.characteristic
                ?: characteristics.values.firstOrNull { cb ->
                    cb.getDescriptor(descriptor.uuid) === descriptor
                }
            val key = parent?.uuid?.toString()?.let { Characteristic.fromUuid(it) } ?: return
            val error = statusError("descriptor", status)
            logger.gattCallback("descriptor", key, descriptor.valueSafe(), error)
            router.handleDescriptorWrite(key, error, generation)
        }

        override fun onCharacteristicChanged(
            callbackGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            routeNotification(callbackGatt, characteristic, value)
        }

        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            callbackGatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            routeNotification(callbackGatt, characteristic, characteristic.value ?: byteArrayOf())
        }
    }

    private fun routeRead(
        callbackGatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        data: ByteArray?,
        status: Int,
    ) {
        if (callbackGatt !== gatt) return
        val key = Characteristic.fromUuid(characteristic.uuid.toString()) ?: return
        val error = statusError("read", status)
        logger.gattCallback("read", key, data, error)
        router.handleCharacteristicRead(key, data, error, generation)
    }

    private fun routeNotification(
        callbackGatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        data: ByteArray,
    ) {
        if (callbackGatt !== gatt) return
        val key = Characteristic.fromUuid(characteristic.uuid.toString()) ?: return
        logger.gattCallback("notify", key, data, null)
        router.handleNotification(key, data, generation)
    }

    // endregion

    // region SDK 26..36 GATT API compatibility

    private data class Connection(
        val gatt: BluetoothGatt,
        val characteristic: BluetoothGattCharacteristic,
        val generation: Long,
    )

    private data class ActiveScan(
        val scanner: BluetoothLeScanner,
        val callback: ScanCallback,
        val producer: ProducerScope<DiscoveredGrinder>,
    )

    private data class DisconnectSnapshot(
        val gatt: BluetoothGatt?,
        val address: String?,
        val pendingConnect: kotlinx.coroutines.CompletableDeferred<Unit>?,
        val pendingServices: kotlinx.coroutines.CompletableDeferred<List<BluetoothGattService>>?,
    )

    private fun connection(characteristic: Characteristic): Connection = synchronized(lock) {
        val currentGatt = gatt
        val cb = characteristics[characteristic]
        if (closed || currentGatt == null || cb == null) throw TransportException.NotConnected
        Connection(currentGatt, cb, generation)
    }

    private fun readCharacteristicCompat(
        targetGatt: BluetoothGatt,
        cb: BluetoothGattCharacteristic,
    ): Boolean = bluetoothCall("read") {
        // BluetoothGatt.readCharacteristic returns boolean on all API levels (26..36).
        targetGatt.readCharacteristic(cb)
    }

    private fun writeCharacteristicCompat(
        targetGatt: BluetoothGatt,
        cb: BluetoothGattCharacteristic,
        data: ByteArray,
    ): Boolean = bluetoothCall("write") {
        if (AndroidGattApi.isApi33OrAbove()) {
            AndroidGattApi.isCallAccepted(
                targetGatt.writeCharacteristic(cb, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            )
        } else {
            @Suppress("DEPRECATION")
            run {
                cb.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                cb.value = data
                targetGatt.writeCharacteristic(cb)
            }
        }
    }

    private fun setNotifyCompat(
        targetGatt: BluetoothGatt,
        cb: BluetoothGattCharacteristic,
        enabled: Boolean,
    ): Boolean {
        val payload = AndroidGattApi.cccPayload(cb.properties, enabled)
            ?: throw TransportException.OperationFailed(
                "setNotify(${if (enabled) "enable" else "disable"} ${cb.uuid})",
                STATUS_UNSUPPORTED_PROPERTIES,
            )
        val descriptor = cb.getDescriptor(CrystalGATT.CCC_DESCRIPTOR_UUID)
            ?: throw TransportException.OperationFailed(
                "setNotify(missing CCC ${CrystalGATT.CCC_DESCRIPTOR_UUID} on ${cb.uuid})",
                STATUS_MISSING_DESCRIPTOR,
            )
        return bluetoothCall("setNotify") {
            if (!targetGatt.setCharacteristicNotification(cb, enabled)) {
                return@bluetoothCall false
            }
            if (AndroidGattApi.isApi33OrAbove()) {
                AndroidGattApi.isCallAccepted(targetGatt.writeDescriptor(descriptor, payload))
            } else {
                @Suppress("DEPRECATION")
                run {
                    descriptor.value = payload
                    targetGatt.writeDescriptor(descriptor)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun BluetoothGattCharacteristic.valueSafe(): ByteArray? =
        if (AndroidGattApi.isApi33OrAbove()) null else runCatching { value }.getOrNull()

    @Suppress("DEPRECATION")
    private fun BluetoothGattDescriptor.valueSafe(): ByteArray? =
        if (AndroidGattApi.isApi33OrAbove()) null else runCatching { value }.getOrNull()

    // endregion

    // region Permissions & preconditions

    private fun ensureNotClosed() {
        if (synchronized(lock) { closed }) throw TransportException.Disconnected
    }

    private fun ensureBluetoothReady(operation: String, permissions: Set<String>) {
        requirePermissions(operation, permissions)
        val btAdapter = adapter ?: throw TransportException.BluetoothUnavailable
        val enabled = bluetoothCall(operation) { btAdapter.isEnabled }
        logger.bluetoothState(if (enabled) "poweredOn" else "poweredOff", enabled)
        if (!enabled) throw TransportException.BluetoothUnavailable
    }

    private fun requirePermissions(operation: String, permissions: Set<String>) {
        if (permissions.isEmpty()) return
        val missing = permissions.any { permission ->
            ContextCompat.checkSelfPermission(appContext, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            logger.permissionDenied(operation)
            throw TransportException.PermissionDenied(operation)
        }
    }

    private inline fun <T> bluetoothCall(operation: String, block: () -> T): T =
        try {
            block()
        } catch (security: SecurityException) {
            logger.permissionDenied(operation)
            throw TransportException.PermissionDenied(operation)
        } catch (illegalState: IllegalStateException) {
            // BluetoothAdapter/BLE stack throws IllegalStateException when Bluetooth is powered off mid-call.
            throw TransportException.BluetoothUnavailable
        }

    private fun statusError(operation: String, status: Int): Throwable? =
        if (AndroidGattApi.isGattSuccess(status)) null else TransportException.OperationFailed(operation, status)

    // endregion

    companion object {
        val DEFAULT_CONNECT_TIMEOUT: Duration = 10.seconds
        private const val CRYSTAL_VALUE_SIZE: Int = 2
        private const val STATUS_CALL_REJECTED: Int = -1
        private const val STATUS_MISSING_DESCRIPTOR: Int = -2
        private const val STATUS_UNSUPPORTED_PROPERTIES: Int = -3
    }
}
