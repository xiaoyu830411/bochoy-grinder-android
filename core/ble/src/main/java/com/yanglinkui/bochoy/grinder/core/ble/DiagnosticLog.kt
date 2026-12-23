package com.yanglinkui.bochoy.grinder.core.ble

import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Local BLE diagnostic log (DECISIONS.md §5): thread-safe ring buffer (default 1000 entries) with
 * ISO-8601 text export. Safe to call synchronously from Android GATT binder callbacks.
 */
class DiagnosticLog(val capacity: Int = DEFAULT_CAPACITY) {

    init {
        require(capacity > 0) { "DiagnosticLog capacity must be positive" }
    }

    enum class Level(val label: String) {
        DEBUG("DEBUG"),
        INFO("INFO"),
        WARNING("WARNING"),
        ERROR("ERROR"),
    }

    data class Entry(
        val timestamp: Instant,
        val category: String,
        val level: Level,
        val message: String,
    )

    private val lock = ReentrantLock()
    private val ring = ArrayDeque<Entry>(capacity.coerceAtMost(4096))

    fun log(
        level: Level,
        category: String,
        message: String,
        timestamp: Instant = Instant.now(),
    ) {
        lock.withLock {
            if (ring.size >= capacity) {
                ring.removeFirst()
            }
            ring.addLast(Entry(timestamp, category, level, message))
        }
    }

    /** Synchronous entry point for binder/callback threads; identical ordering and durability to [log]. */
    fun logSync(
        level: Level,
        category: String,
        message: String,
        timestamp: Instant = Instant.now(),
    ) = log(level, category, message, timestamp)

    fun entries(): List<Entry> = lock.withLock { ring.toList() }

    /** One line per entry: `ISO-8601 [LEVEL] category: message\n`. */
    fun export(): String {
        val snapshot = entries()
        if (snapshot.isEmpty()) return ""
        val builder = StringBuilder(snapshot.size * 80)
        for (entry in snapshot) {
            builder.append(ISO_FORMATTER.format(entry.timestamp))
                .append(" [").append(entry.level.label).append("] ")
                .append(entry.category).append(": ").append(entry.message).append('\n')
        }
        return builder.toString()
    }

    fun clear() {
        lock.withLock { ring.clear() }
    }

    companion object {
        const val DEFAULT_CAPACITY: Int = 1000
        private val ISO_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT
    }
}

internal object BleDiagnosticFormat {
    fun hex(data: ByteArray): String =
        data.joinToString(separator = " ") { "%02X".format(it.toInt() and 0xFF) }

    fun describeError(error: Throwable): String =
        "${error.javaClass.simpleName}: ${error.message ?: "no message"}"
}
