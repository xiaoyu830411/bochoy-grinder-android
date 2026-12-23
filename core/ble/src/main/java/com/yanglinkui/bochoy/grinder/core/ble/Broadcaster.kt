package com.yanglinkui.bochoy.grinder.core.ble

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

/**
 * Thread-safe hot broadcast hub for multiple collectors (controller, session tracker, UI).
 *
 * Each active collector receives every element yielded after its subscription is established.
 * [finish] closes all currently registered collectors after draining buffered elements, while a
 * later subscription starts a fresh open stream (matching a transport reset/new session).
 */
internal class Broadcaster<T> {

    private val lock = Any()
    private val channels = mutableSetOf<Channel<T>>()

    fun asFlow(): SubscribableFlow<T> = BroadcasterFlow(this)

    internal fun createFlow(onSubscribed: (() -> Unit)? = null): Flow<T> = flow {
        val channel = Channel<T>(Channel.UNLIMITED)
        synchronized(lock) {
            channels.add(channel)
        }
        try {
            onSubscribed?.invoke()
            for (item in channel) {
                emit(item)
            }
        } finally {
            synchronized(lock) { channels.remove(channel) }
            channel.close()
        }
    }

    fun yield(element: T) {
        val snapshot = synchronized(lock) { channels.toList() }
        for (channel in snapshot) {
            channel.trySend(element)
        }
    }

    fun finish() {
        val snapshot = synchronized(lock) {
            val copy = channels.toList()
            channels.clear()
            copy
        }
        for (channel in snapshot) {
            channel.close()
        }
    }
}

/** A [Flow] that can notify a subscriber once its underlying hot-stream registration is active. */
interface SubscribableFlow<out T> : Flow<T> {
    fun setOnSubscribed(listener: (() -> Unit)?)
}

private class BroadcasterFlow<T>(private val broadcaster: Broadcaster<T>) : SubscribableFlow<T> {
    @Volatile
    private var onSubscribed: (() -> Unit)? = null

    override fun setOnSubscribed(listener: (() -> Unit)?) {
        onSubscribed = listener
    }

    override suspend fun collect(collector: FlowCollector<T>) {
        broadcaster.createFlow { onSubscribed?.invoke() }.collect(collector)
    }
}
