package com.yanglinkui.bochoy.grinder.core.ble

import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** DECISIONS.md §5: thread-safe 1000-entry ring buffer with ISO-8601 export. */
class DiagnosticLogTest {

    private val t0 = Instant.EPOCH

    @Test
    fun `appends entries in order`() {
        val log = DiagnosticLog()
        log.log(DiagnosticLog.Level.INFO, "ble", "connected", t0)
        log.logSync(DiagnosticLog.Level.WARNING, "ble", "notify dropped", t0)
        val entries = log.entries()
        assertEquals(listOf("connected", "notify dropped"), entries.map { it.message })
        assertEquals(listOf(DiagnosticLog.Level.INFO, DiagnosticLog.Level.WARNING), entries.map { it.level })
        assertEquals(listOf("ble", "ble"), entries.map { it.category })
    }

    @Test
    fun `default ring buffer evicts oldest beyond 1000 entries`() {
        val log = DiagnosticLog()
        for (i in 0 until 1005) {
            log.log(DiagnosticLog.Level.DEBUG, "ble", "m$i", t0)
        }
        val entries = log.entries()
        assertEquals(1000, entries.size)
        assertEquals("m5", entries.first().message)
        assertEquals("m1004", entries.last().message)
    }

    @Test
    fun `custom capacity evicts oldest entries`() {
        val log = DiagnosticLog(capacity = 3)
        for (i in 0 until 5) {
            log.log(DiagnosticLog.Level.DEBUG, "ble", "m$i", t0)
        }
        assertEquals(listOf("m2", "m3", "m4"), log.entries().map { it.message })
    }

    @Test
    fun `export formats one ISO-8601 line per entry`() {
        val log = DiagnosticLog()
        log.log(DiagnosticLog.Level.ERROR, "ble", "write failed 0x2103", t0)
        log.logSync(DiagnosticLog.Level.INFO, "BLE", "connect started", Instant.parse("2026-12-12T10:15:30.123Z"))
        assertEquals(
            "1970-01-01T00:00:00Z [ERROR] ble: write failed 0x2103\n" +
                "2026-12-12T10:15:30.123Z [INFO] BLE: connect started\n",
            log.export(),
        )
    }

    @Test
    fun `empty log exports empty string and clear removes all entries`() {
        val log = DiagnosticLog()
        assertEquals("", log.export())
        log.log(DiagnosticLog.Level.INFO, "ble", "x", t0)
        log.clear()
        assertTrue(log.entries().isEmpty())
        assertEquals("", log.export())
    }

    @Test
    fun `concurrent logging from multiple threads preserves every entry up to capacity`() {
        val log = DiagnosticLog(capacity = 1000)
        val threads = 8
        val perThread = 200
        val executor = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(1)
        for (t in 0 until threads) {
            executor.submit {
                latch.await()
                for (i in 0 until perThread) {
                    log.logSync(DiagnosticLog.Level.DEBUG, "thread-$t", "msg-$i", t0)
                }
            }
        }
        latch.countDown()
        executor.shutdown()
        assertTrue(executor.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(1000, log.entries().size)
        assertEquals(1000, log.export().lines().count { it.isNotEmpty() })
    }
}
