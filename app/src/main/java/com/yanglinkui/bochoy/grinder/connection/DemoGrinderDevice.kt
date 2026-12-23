package com.yanglinkui.bochoy.grinder.connection

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.BootCommand
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import com.yanglinkui.bochoy.grinder.core.ble.FakeGattTransport
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Script that makes FakeGattTransport behave like the demo grinder, not like real firmware timing. */
class DemoGrinderDevice(
    private val transport: FakeGattTransport,
    private val scope: CoroutineScope,
    private val sessionDuration: Duration = 8.seconds,
    private val adjustmentDuration: Duration = 500.milliseconds,
) {
    private var servo = 0
    private var motor = 0
    private var feed = 0
    private var pendingTarget = 0
    private var systemState = 0
    private var adjustmentEndTask: Job? = null
    private var sessionEndTask: Job? = null

    init {
        syncRegisters()
        transport.setOnWrite { characteristic, value -> handleWrite(characteristic, value) }
    }

    private fun handleWrite(characteristic: Characteristic, value: Int) {
        when (characteristic) {
            Characteristic.TARGET_ANGLE -> pendingTarget = value
            Characteristic.BOOT_SIGN -> when (value) {
                BootCommand.APPLY_TARGET.rawValue -> beginAdjustment()
                BootCommand.SMART_START.rawValue -> beginSession()
                BootCommand.STOP.rawValue -> finishSession()
            }
            Characteristic.MOTOR_RPM -> {
                motor = value
                syncRegisters()
            }
            Characteristic.FEED_RPM -> {
                feed = value
                syncRegisters()
            }
            else -> Unit
        }
    }

    private fun beginAdjustment() {
        adjustmentEndTask?.cancel()
        servo = pendingTarget
        systemState = 1
        syncRegisters()
        transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        adjustmentEndTask = scope.launch {
            delay(adjustmentDuration)
            systemState = 0
            syncRegisters()
            transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        }
    }

    private fun beginSession() {
        sessionEndTask?.cancel()
        systemState = 1
        syncRegisters()
        transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        sessionEndTask = scope.launch {
            delay(sessionDuration)
            finishSession()
        }
    }

    fun simulatePhysicalSession(autoFinishAfter: Duration? = null) {
        beginSession()
        sessionEndTask?.cancel()
        val duration = autoFinishAfter ?: return
        sessionEndTask = scope.launch {
            delay(duration)
            finishSession()
        }
    }

    private fun finishSession() {
        sessionEndTask?.cancel()
        systemState = 0
        syncRegisters()
        transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
    }

    private fun syncRegisters() {
        transport.setReadValues(
            mapOf(
                Characteristic.SERVO_ANGLE to servo,
                Characteristic.TARGET_ANGLE to pendingTarget,
                Characteristic.MOTOR_RPM to motor,
                Characteristic.FEED_RPM to feed,
                Characteristic.SYSTEM_STATE to systemState,
            ),
        )
    }

    fun close() {
        adjustmentEndTask?.cancel()
        sessionEndTask?.cancel()
        transport.setOnWrite(null)
    }
}
