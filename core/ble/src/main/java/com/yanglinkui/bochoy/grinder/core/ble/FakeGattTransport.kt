package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.ZERO
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Scriptable in-memory [GATTTransport] for JVM unit tests, session tests, previews, and demo mode
 * (DECISIONS.md §5 layer 2). Thread-safe; delays use coroutine [delay] so `coroutines-test` virtual
 * time controls them deterministically.
 */
class FakeGattTransport : GATTTransport {

    sealed interface Operation {
        val characteristic: Characteristic

        data class Write(
            override val characteristic: Characteristic,
            val value: Int,
        ) : Operation

        data class Read(
            override val characteristic: Characteristic,
        ) : Operation

        data class Subscribe(
            override val characteristic: Characteristic,
            val enabled: Boolean = true,
        ) : Operation
    }

    class FakeTransportException(
        val kind: Kind,
        val characteristic: Characteristic,
    ) : Exception("${kind.name} for ${characteristic.name}") {
        enum class Kind { WRITE_FAILED, READ_FAILED, SUBSCRIBE_FAILED }
    }

    private val lock = ReentrantLock()
    private val broadcaster = Broadcaster<GATTNotification>()
    private val connectedFlow = MutableStateFlow(true)

    val isConnected: StateFlow<Boolean> = connectedFlow.asStateFlow()

    override val notifications: SubscribableFlow<GATTNotification> = broadcaster.asFlow()

    private val ops = mutableListOf<Operation>()
    private val readValues = mutableMapOf<Characteristic, Int>()
    private val rawReadData = mutableMapOf<Characteristic, ByteArray>()
    private val writeFailures = mutableSetOf<Characteristic>()
    private val readFailures = mutableSetOf<Characteristic>()
    private val subscribeFailures = mutableSetOf<Characteristic>()
    private val nextWriteFailures = mutableSetOf<Characteristic>()
    private val nextReadFailures = mutableSetOf<Characteristic>()
    private val nextSubscribeFailures = mutableSetOf<Characteristic>()

    private var defaultWriteDelay: Duration = ZERO
    private var defaultReadDelay: Duration = ZERO
    private var defaultSubscribeDelay: Duration = ZERO
    private val writeDelays = mutableMapOf<Characteristic, Duration>()
    private val readDelays = mutableMapOf<Characteristic, Duration>()
    private val subscribeDelays = mutableMapOf<Characteristic, Duration>()

    private var onWrite: (suspend (Characteristic, Int) -> Unit)? = null
    private var onRead: (suspend (Characteristic) -> Unit)? = null

    fun operations(): List<Operation> = lock.withLock { ops.toList() }

    fun clearOperations() {
        lock.withLock { ops.clear() }
    }

    fun setConnected(connected: Boolean) {
        if (connected) {
            connectedFlow.value = true
        } else {
            disconnect()
        }
    }

    fun connect() {
        connectedFlow.value = true
    }

    /** Simulates a BLE disconnect: subsequent GATT calls fail and current notification collectors finish. */
    fun disconnect() {
        connectedFlow.value = false
        broadcaster.finish()
    }

    fun simulateDisconnect() = disconnect()

    fun setReadValue(characteristic: Characteristic, value: Int) {
        require(value in 0..0xFFFF) { "UInt16 value out of range: $value" }
        lock.withLock {
            readValues[characteristic] = value
            rawReadData.remove(characteristic)
        }
    }

    fun setReadValues(values: Map<Characteristic, Int>) {
        lock.withLock {
            for ((characteristic, value) in values) {
                require(value in 0..0xFFFF) { "UInt16 value out of range: $value" }
                readValues[characteristic] = value
                rawReadData.remove(characteristic)
            }
        }
    }

    /** Overrides the raw read bytes for [characteristic] (e.g. malformed length). Pass `null` to clear. */
    fun setRawReadData(characteristic: Characteristic, data: ByteArray?) {
        lock.withLock {
            if (data == null) rawReadData.remove(characteristic) else rawReadData[characteristic] = data.copyOf()
        }
    }

    fun setWriteFailures(characteristics: Set<Characteristic>) {
        lock.withLock { writeFailures.apply { clear(); addAll(characteristics) } }
    }

    fun setReadFailures(characteristics: Set<Characteristic>) {
        lock.withLock { readFailures.apply { clear(); addAll(characteristics) } }
    }

    fun setSubscribeFailures(characteristics: Set<Characteristic>) {
        lock.withLock { subscribeFailures.apply { clear(); addAll(characteristics) } }
    }

    fun failNextWrite(characteristic: Characteristic) {
        lock.withLock { nextWriteFailures.add(characteristic) }
    }

    fun failNextRead(characteristic: Characteristic) {
        lock.withLock { nextReadFailures.add(characteristic) }
    }

    fun failNextSubscribe(characteristic: Characteristic) {
        lock.withLock { nextSubscribeFailures.add(characteristic) }
    }

    fun setWriteDelay(delay: Duration) {
        lock.withLock { defaultWriteDelay = delay }
    }

    fun setWriteDelay(characteristic: Characteristic, delay: Duration) {
        lock.withLock { writeDelays[characteristic] = delay }
    }

    fun setReadDelay(delay: Duration) {
        lock.withLock { defaultReadDelay = delay }
    }

    fun setReadDelay(characteristic: Characteristic, delay: Duration) {
        lock.withLock { readDelays[characteristic] = delay }
    }

    fun setSubscribeDelay(delay: Duration) {
        lock.withLock { defaultSubscribeDelay = delay }
    }

    fun setSubscribeDelay(characteristic: Characteristic, delay: Duration) {
        lock.withLock { subscribeDelays[characteristic] = delay }
    }

    /** Invoked after a successful write (never on injected failure), e.g. to simulate device reactions. */
    fun setOnWrite(handler: (suspend (Characteristic, Int) -> Unit)?) {
        lock.withLock { onWrite = handler }
    }

    /** Invoked before returning a read value, e.g. to simulate a slow final verification read. */
    fun setOnRead(handler: (suspend (Characteristic) -> Unit)?) {
        lock.withLock { onRead = handler }
    }

    fun simulateNotification(characteristic: Characteristic, value: Int) {
        simulateRawNotification(characteristic, CrystalCodec.encode(value))
    }

    fun simulateRawNotification(characteristic: Characteristic, data: ByteArray) {
        if (!connectedFlow.value) return
        broadcaster.yield(GATTNotification(characteristic, data.copyOf()))
    }

    override suspend fun writeWithResponse(data: ByteArray, to: Characteristic) {
        ensureConnected()
        val value = CrystalCodec.decode(data)
            ?: throw FakeTransportException(FakeTransportException.Kind.WRITE_FAILED, to)
        val (delayDuration, shouldFail, handler) = lock.withLock {
            ops.add(Operation.Write(to, value))
            val fail = writeFailures.contains(to) || nextWriteFailures.remove(to)
            Triple(writeDelays[to] ?: defaultWriteDelay, fail, onWrite)
        }
        if (delayDuration > ZERO) delay(delayDuration)
        if (shouldFail) throw FakeTransportException(FakeTransportException.Kind.WRITE_FAILED, to)
        ensureConnected()
        handler?.invoke(to, value)
    }

    override suspend fun read(characteristic: Characteristic): ByteArray {
        ensureConnected()
        val (delayDuration, shouldFail, rawData, value, handler) = lock.withLock {
            ops.add(Operation.Read(characteristic))
            val fail = readFailures.contains(characteristic) || nextReadFailures.remove(characteristic)
            ReadSnapshot(
                readDelays[characteristic] ?: defaultReadDelay,
                fail,
                rawReadData[characteristic]?.copyOf(),
                readValues[characteristic] ?: 0,
                onRead,
            )
        }
        if (delayDuration > ZERO) delay(delayDuration)
        handler?.invoke(characteristic)
        if (shouldFail) throw FakeTransportException(FakeTransportException.Kind.READ_FAILED, characteristic)
        ensureConnected()
        return rawData ?: CrystalCodec.encode(value)
    }

    override suspend fun setNotify(enabled: Boolean, forCharacteristic: Characteristic) {
        ensureConnected()
        val (delayDuration, shouldFail) = lock.withLock {
            ops.add(Operation.Subscribe(forCharacteristic, enabled))
            val fail = subscribeFailures.contains(forCharacteristic) || nextSubscribeFailures.remove(forCharacteristic)
            (subscribeDelays[forCharacteristic] ?: defaultSubscribeDelay) to fail
        }
        if (delayDuration > ZERO) delay(delayDuration)
        if (shouldFail) {
            throw FakeTransportException(FakeTransportException.Kind.SUBSCRIBE_FAILED, forCharacteristic)
        }
        ensureConnected()
    }

    /** Clears all scripting and recorded operations, closes old notification collectors, and reconnects. */
    fun reset() {
        disconnect()
        lock.withLock {
            ops.clear()
            readValues.clear()
            rawReadData.clear()
            writeFailures.clear()
            readFailures.clear()
            subscribeFailures.clear()
            nextWriteFailures.clear()
            nextReadFailures.clear()
            nextSubscribeFailures.clear()
            defaultWriteDelay = ZERO
            defaultReadDelay = ZERO
            defaultSubscribeDelay = ZERO
            writeDelays.clear()
            readDelays.clear()
            subscribeDelays.clear()
            onWrite = null
            onRead = null
        }
        connectedFlow.value = true
    }

    fun close() = disconnect()

    private fun ensureConnected() {
        if (!connectedFlow.value) throw TransportException.NotConnected
    }

    private data class ReadSnapshot(
        val delay: Duration,
        val shouldFail: Boolean,
        val rawData: ByteArray?,
        val value: Int,
        val handler: (suspend (Characteristic) -> Unit)?,
    )
}
