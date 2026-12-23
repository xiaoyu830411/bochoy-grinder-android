package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Single-outstanding-operation GATT request router and FIFO queue.
 *
 * Android's [android.bluetooth.BluetoothGatt] supports only one in-flight operation per connection.
 * This router enforces that invariant even if callers bypass [GrinderController], matches binder
 * callbacks to the active operation by type + characteristic UUID + connection [generation], routes
 * unsolicited value changes to [onNotification], ignores stale callbacks, and fails unresponsive
 * reads/writes/descriptor writes after [operationTimeout] (default 5 seconds, DECISIONS.md §4).
 */
class GATTRequestRouter(
    private val scope: CoroutineScope,
    private val operationTimeout: Duration = DEFAULT_OPERATION_TIMEOUT,
    private val onNotification: (Characteristic, ByteArray) -> Unit = { _, _ -> },
    private val onStaleCallback: ((String) -> Unit)? = null,
) {

    enum class OperationType { READ, WRITE, DESCRIPTOR }

    private data class RequestSlot(
        val type: OperationType,
        val characteristic: Characteristic,
        val generation: Long,
    )

    private class PendingOperation(
        val id: Long,
        val type: OperationType,
        val characteristic: Characteristic,
        val generation: Long,
        val perform: () -> Boolean,
        val deferred: CompletableDeferred<Any?> = CompletableDeferred(),
        var timeoutJob: Job? = null,
        var callAccepted: Boolean = false,
    ) {
        val slot get() = RequestSlot(type, characteristic, generation)
    }

    private val lock = Any()
    private val ids = AtomicLong(0)
    private val queue = ArrayDeque<PendingOperation>()
    private var active: PendingOperation? = null
    private var closedError: Throwable? = null
    private var currentGeneration: Long = 0L
    private val abandonedSlots = mutableSetOf<RequestSlot>()

    /** Total operations not yet completed (1 active + queued). */
    val pendingCount: Int
        get() = synchronized(lock) { queue.size + (if (active != null) 1 else 0) }

    /** Number of currently in-flight GATT operations (always 0 or 1). */
    val activeCount: Int
        get() = synchronized(lock) { if (active != null) 1 else 0 }

    val isClosed: Boolean
        get() = synchronized(lock) { closedError != null }

    fun currentGeneration(): Long = synchronized(lock) { currentGeneration }

    /** Starts a new connection generation, invalidating callbacks from any prior [android.bluetooth.BluetoothGatt]. */
    fun beginGeneration(): Long = synchronized(lock) {
        currentGeneration += 1
        abandonedSlots.clear()
        currentGeneration
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun executeRead(
        characteristic: Characteristic,
        generation: Long,
        perform: () -> Boolean,
    ): ByteArray = enqueue(OperationType.READ, characteristic, generation, perform) as ByteArray

    suspend fun executeWrite(
        characteristic: Characteristic,
        generation: Long,
        perform: () -> Boolean,
    ) {
        enqueue(OperationType.WRITE, characteristic, generation, perform)
    }

    suspend fun executeDescriptorWrite(
        characteristic: Characteristic,
        generation: Long,
        perform: () -> Boolean,
    ) {
        enqueue(OperationType.DESCRIPTOR, characteristic, generation, perform)
    }

    private suspend fun enqueue(
        type: OperationType,
        characteristic: Characteristic,
        generation: Long,
        perform: () -> Boolean,
    ): Any? {
        val op = PendingOperation(ids.incrementAndGet(), type, characteristic, generation, perform)
        val shouldStart: Boolean
        synchronized(lock) {
            closedError?.let { throw it }
            if (generation != currentGeneration) throw TransportException.Disconnected
            if (active == null) {
                active = op
                shouldStart = true
            } else {
                queue.addLast(op)
                shouldStart = false
            }
        }
        if (shouldStart) start(op)
        try {
            return op.deferred.await()
        } finally {
            if (!op.deferred.isCompleted) {
                cancel(op)
            }
        }
    }

    private fun start(op: PendingOperation) {
        val rejected = synchronized(lock) {
            val error = closedError
            if (error != null || active?.id != op.id) {
                op.deferred.completeResult(Result.failure(error ?: TransportException.Disconnected))
                return
            }
            if (op.deferred.isCompleted) {
                active = null
                true
            } else if (op.slot in abandonedSlots) {
                // Android callbacks carry no request ID. Never let a late response complete a newer
                // operation on the same characteristic; reconnect or drain that old response first.
                op.deferred.completeResult(Result.failure(TransportException.Disconnected))
                active = null
                true
            } else {
                if (operationTimeout > Duration.ZERO) {
                    op.timeoutJob = scope.launch {
                        delay(operationTimeout)
                        timeout(op)
                    }
                }
                false
            }
        }
        if (rejected) {
            startNextIfAvailable()
            return
        }
        val accepted = try {
            op.perform()
        } catch (error: Throwable) {
            complete(op, Result.failure(error))
            return
        }
        synchronized(lock) { op.callAccepted = accepted }
        if (!accepted) {
            complete(
                op,
                Result.failure(TransportException.OperationFailed(op.type.name, STATUS_CALL_REJECTED)),
            )
        }
    }

    private fun timeout(op: PendingOperation) {
        synchronized(lock) {
            if (active?.id == op.id && op.callAccepted) abandonedSlots += op.slot
        }
        val completed = complete(op, Result.failure(TransportException.Timeout))
        if (completed) {
            onStaleCallback?.invoke("timeout ${op.type} ${op.characteristic.name} requestID=${op.id}")
        }
    }

    private fun cancel(op: PendingOperation) {
        val removedFromQueue = synchronized(lock) {
            val index = queue.indexOfFirst { it.id == op.id }
            if (index >= 0) {
                queue.removeAt(index)
                true
            } else {
                if (active?.id == op.id && op.callAccepted) abandonedSlots += op.slot
                false
            }
        }
        if (removedFromQueue) {
            op.deferred.cancel()
        } else {
            complete(op, Result.failure(CancellationException("GATT request ${op.id} cancelled")))
        }
    }

    private fun complete(op: PendingOperation, result: Result<Any?>): Boolean {
        val next: PendingOperation?
        synchronized(lock) {
            if (active?.id != op.id) return false
            active = null
            op.timeoutJob?.cancel()
            next = if (closedError == null && queue.isNotEmpty()) {
                queue.removeFirst().also { active = it }
            } else {
                null
            }
        }
        op.deferred.completeResult(result)
        if (next != null) start(next)
        return true
    }

    private fun startNextIfAvailable() {
        val next = synchronized(lock) {
            if (closedError != null || active != null || queue.isEmpty()) {
                null
            } else {
                queue.removeFirst().also { active = it }
            }
        }
        if (next != null) start(next)
    }

    fun handleCharacteristicRead(
        characteristic: Characteristic,
        data: ByteArray?,
        error: Throwable?,
        generation: Long,
    ) {
        if (drainAbandoned(OperationType.READ, characteristic, generation, "read")) return
        val op = matchingActive(OperationType.READ, characteristic, generation, "read") ?: return
        complete(op, if (error != null) Result.failure(error) else Result.success(data ?: byteArrayOf()))
    }

    fun handleCharacteristicWrite(
        characteristic: Characteristic,
        error: Throwable?,
        generation: Long,
    ) {
        if (drainAbandoned(OperationType.WRITE, characteristic, generation, "write")) return
        val op = matchingActive(OperationType.WRITE, characteristic, generation, "write") ?: return
        complete(op, if (error != null) Result.failure(error) else Result.success(null))
    }

    fun handleDescriptorWrite(
        characteristic: Characteristic,
        error: Throwable?,
        generation: Long,
    ) {
        if (drainAbandoned(OperationType.DESCRIPTOR, characteristic, generation, "descriptor")) return
        val op = matchingActive(OperationType.DESCRIPTOR, characteristic, generation, "descriptor") ?: return
        complete(op, if (error != null) Result.failure(error) else Result.success(null))
    }

    fun handleNotification(characteristic: Characteristic, data: ByteArray, generation: Long) {
        synchronized(lock) {
            if (closedError != null || generation != currentGeneration) {
                onStaleCallback?.invoke("notification ${characteristic.name} stale generation=$generation")
                return
            }
        }
        onNotification(characteristic, data)
    }

    private fun drainAbandoned(
        type: OperationType,
        characteristic: Characteristic,
        generation: Long,
        label: String,
    ): Boolean {
        val drained = synchronized(lock) {
            generation == currentGeneration && abandonedSlots.remove(RequestSlot(type, characteristic, generation))
        }
        if (drained) onStaleCallback?.invoke("$label ${characteristic.name} late response drained")
        return drained
    }

    private fun matchingActive(
        type: OperationType,
        characteristic: Characteristic,
        generation: Long,
        label: String,
    ): PendingOperation? {
        synchronized(lock) {
            if (closedError != null) return null
            if (generation != currentGeneration) {
                onStaleCallback?.invoke("$label ${characteristic.name} stale generation=$generation")
                return null
            }
            val current = active
            if (current == null) {
                onStaleCallback?.invoke("$label ${characteristic.name} no active op")
                return null
            }
            if (current.type != type || current.characteristic != characteristic) {
                onStaleCallback?.invoke(
                    "$label ${characteristic.name} mismatched active=${current.type}:${current.characteristic.name}"
                )
                return null
            }
            return current
        }
    }

    /** Fails the active and all queued operations and rejects future operations until a new router is used. */
    fun close(error: Throwable) {
        val toFail: List<PendingOperation>
        synchronized(lock) {
            if (closedError != null) return
            closedError = error
            currentGeneration += 1
            toFail = buildList {
                active?.let { add(it) }
                addAll(queue)
            }
            active = null
            queue.clear()
        }
        for (op in toFail) {
            op.timeoutJob?.cancel()
            op.deferred.completeResult(Result.failure(error))
        }
    }

    private fun <T> CompletableDeferred<T>.completeResult(result: Result<T>) {
        result.fold({ complete(it) }, { completeExceptionally(it) })
    }

    companion object {
        val DEFAULT_OPERATION_TIMEOUT: Duration = 5.seconds
        private const val STATUS_CALL_REJECTED: Int = -1
    }
}
