package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.BootCommand
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Latest known register snapshot for a single grinder (PROTOCOL.md §6.2, §7).
 *
 * Nullable fields mean "not yet read / unreadable", never zero by default.
 */
data class GrinderSnapshot(
    val state: GrinderSystemState? = null,
    val currentSetting: Int? = null,
    val targetSetting: Int? = null,
    val motorRPM: Int? = null,
    val feed: Int? = null,
)

/**
 * Single-grinder controller with explicit coroutine [Mutex] serialization across reads and writes.
 *
 * Guarantees (PROTOCOL.md §5, §7, §8, §10.3; DECISIONS.md §4; ADR 0003, 0014):
 * - All multi-step commands (`TF_ANGLE -> BOOT_SIGN=5`, full parameter push, idle precheck + write,
 *   final readback) execute as one atomic serial unit so concurrent commands never interleave.
 * - All writes are validated locally before touching the transport; SYS_STATE and SERVO_ANGLE are
 *   never written; [start] exposes only smart start (`BOOT_SIGN=3`); [stop] writes only `BOOT_SIGN=4`.
 * - Unknown/undefined SYS_STATE values are never treated as safe idle.
 * - Performs no automatic writes, retries, starts, or stops beyond explicit method calls.
 */
class GrinderController(
    private val transport: GATTTransport,
    private val diagnostics: DiagnosticLog? = null,
) {

    private val mutex = Mutex()
    private val snapshotFlow = MutableStateFlow(GrinderSnapshot())

    val snapshot: StateFlow<GrinderSnapshot> = snapshotFlow.asStateFlow()

    /**
     * Connection initialization (DECISIONS.md §4):
     * 1. Required subscriptions ([CrystalGATT.REQUIRED_SUBSCRIPTIONS]); any failure aborts.
     * 2. Optional subscriptions ([CrystalGATT.OPTIONAL_SUBSCRIPTIONS]) in stable order; failures tolerated.
     * 3. Active `SYS_STATE` read and valid 2-byte decode are mandatory (valid unknown raw values allowed).
     * 4. Initial reads in order SERVO_ANGLE, TARGET_ANGLE, MOTOR_RPM, FEED_RPM — each independently tolerant.
     */
    suspend fun initialize() = serial {
        for (characteristic in CrystalGATT.REQUIRED_SUBSCRIPTIONS) {
            try {
                transport.setNotify(true, characteristic)
            } catch (error: Throwable) {
                diagnostics?.logSync(
                    DiagnosticLog.Level.ERROR,
                    "INIT",
                    "required subscription failed characteristic=${characteristic.name}: ${error.message}",
                )
                throw GrinderControllerException.RequiredSubscriptionFailed(characteristic, error)
            }
        }
        for (characteristic in CrystalGATT.OPTIONAL_SUBSCRIPTIONS) {
            try {
                transport.setNotify(true, characteristic)
            } catch (error: Throwable) {
                diagnostics?.logSync(
                    DiagnosticLog.Level.WARNING,
                    "INIT",
                    "optional subscription failed characteristic=${characteristic.name}: ${error.message}",
                )
            }
        }

        val stateData = transport.read(Characteristic.SYSTEM_STATE)
        val state = GrinderSystemState.fromBytes(stateData)
            ?: throw GrinderControllerException.SystemStateUnavailable
        snapshotFlow.update { it.copy(state = state) }

        readOptionalInitial(Characteristic.SERVO_ANGLE) { snapshot, value -> snapshot.copy(currentSetting = value) }
        readOptionalInitial(Characteristic.TARGET_ANGLE) { snapshot, value -> snapshot.copy(targetSetting = value) }
        readOptionalInitial(Characteristic.MOTOR_RPM) { snapshot, value -> snapshot.copy(motorRPM = value) }
        readOptionalInitial(Characteristic.FEED_RPM) { snapshot, value -> snapshot.copy(feed = value) }
    }

    /** Freshly reads SYS_STATE in the shared serial queue and publishes it to [snapshot]. */
    suspend fun readSystemState(): GrinderSystemState = serial {
        val data = transport.read(Characteristic.SYSTEM_STATE)
        val state = GrinderSystemState.fromBytes(data)
            ?: throw GrinderControllerException.SystemStateUnavailable
        snapshotFlow.update { it.copy(state = state) }
        state
    }

    /** Writes `TF_ANGLE` then `BOOT_SIGN=5` as one serial unit (PROTOCOL.md §5.2). */
    suspend fun setGrindSetting(grind: Int) {
        val target = validated(grind, Characteristic.TARGET_ANGLE)
        val apply = CrystalCodec.encode(BootCommand.APPLY_TARGET.rawValue)
        serial {
            transport.writeWithResponse(target, Characteristic.TARGET_ANGLE)
            transport.writeWithResponse(apply, Characteristic.BOOT_SIGN)
            snapshotFlow.update { it.copy(targetSetting = grind) }
        }
    }

    /** Pushes grind -> motor -> feed in order, aborting on first failure without rollback (§8). */
    suspend fun pushAll(parameters: GrindParameters) =
        pushAll(parameters.grind, parameters.motor, parameters.feed)

    suspend fun pushAll(grind: Int, motor: Int, feed: Int) {
        val target = validated(grind, Characteristic.TARGET_ANGLE)
        val apply = CrystalCodec.encode(BootCommand.APPLY_TARGET.rawValue)
        val motorData = validated(motor, Characteristic.MOTOR_RPM)
        val feedData = validated(feed, Characteristic.FEED_RPM)
        serial {
            transport.writeWithResponse(target, Characteristic.TARGET_ANGLE)
            transport.writeWithResponse(apply, Characteristic.BOOT_SIGN)
            transport.writeWithResponse(motorData, Characteristic.MOTOR_RPM)
            transport.writeWithResponse(feedData, Characteristic.FEED_RPM)
        }
    }

    /**
     * Prechecks freshly read `SYS_STATE == 0` and pushes parameters in the same serial unit (ADR 0014).
     *
     * [onParameterAdjustment] runs after `TF_ANGLE` succeeds and **before** `BOOT_SIGN=5` is written,
     * so a fast `SYS_STATE=1` notification is classified as burr adjustment. [onParameterAdjustmentCancelled]
     * runs only if the `BOOT_SIGN=5` write itself fails; once `BOOT_SIGN=5` succeeds, the adjustment
     * context must persist until real idle even if `MT_RPM`/`XD_RPM` subsequently fail.
     */
    suspend fun pushAllForAdjustment(
        parameters: GrindParameters,
        onParameterAdjustment: (suspend () -> Unit)? = null,
        onParameterAdjustmentCancelled: (suspend () -> Unit)? = null,
    ) = pushAllForAdjustment(parameters.grind, parameters.motor, parameters.feed, onParameterAdjustment, onParameterAdjustmentCancelled)

    suspend fun pushAllForAdjustment(
        grind: Int,
        motor: Int,
        feed: Int,
        onParameterAdjustment: (suspend () -> Unit)? = null,
        onParameterAdjustmentCancelled: (suspend () -> Unit)? = null,
    ): ParameterPushOutcome {
        val target = validated(grind, Characteristic.TARGET_ANGLE)
        val apply = CrystalCodec.encode(BootCommand.APPLY_TARGET.rawValue)
        val motorData = validated(motor, Characteristic.MOTOR_RPM)
        val feedData = validated(feed, Characteristic.FEED_RPM)

        val result = serial {
            val stateData = readBeforeWrite(Characteristic.SYSTEM_STATE)
            val rawState = CrystalCodec.decode(stateData)
                ?: throw GrinderCommandException.NotWritten(
                    GrinderControllerException.ParameterDecodeFailed(Characteristic.SYSTEM_STATE),
                )
            val state = GrinderSystemState.fromRawValue(rawState)
            if (!state.isKnownSafeIdle) return@serial state to null

            val servo = readPreflightValue(Characteristic.SERVO_ANGLE)
            val motorRead = readPreflightValue(Characteristic.MOTOR_RPM)
            val feedRead = readPreflightValue(Characteristic.FEED_RPM)
            if (parametersMatch(grind, motor, feed, servo, motorRead, feedRead)) {
                return@serial state to ParameterPushOutcome.AlreadyInPlace(state)
            }

            writeUnknown(GrinderCommandStep.TARGET_ANGLE, target, Characteristic.TARGET_ANGLE)
            onParameterAdjustment?.invoke()
            try {
                transport.writeWithResponse(apply, Characteristic.BOOT_SIGN)
            } catch (error: Throwable) {
                onParameterAdjustmentCancelled?.invoke()
                throw GrinderCommandException.WriteUnknown(GrinderCommandStep.APPLY_ADJUSTMENT, error)
            }
            writeUnknown(GrinderCommandStep.MOTOR_RPM, motorData, Characteristic.MOTOR_RPM)
            writeUnknown(GrinderCommandStep.FEED_RPM, feedData, Characteristic.FEED_RPM)
            state to ParameterPushOutcome.AdjustmentStarted
        }

        snapshotFlow.update { it.copy(state = result.first) }
        val outcome = result.second
            ?: throw GrinderCommandException.NotWritten(
                GrinderControllerException.UnsafeParameterState(result.first),
            )
        snapshotFlow.update {
            it.copy(currentSetting = grind, targetSetting = grind, motorRPM = motor, feed = feed)
        }
        return outcome
    }

    /**
     * Single sequential readback of SERVO_ANGLE, MOTOR_RPM, FEED_RPM after real idle (ADR 0014).
     * All three must equal the pushed values; no polling, retry, or rewrite occurs here.
     */
    suspend fun verifyParameters(parameters: GrindParameters) =
        verifyParameters(parameters.grind, parameters.motor, parameters.feed)

    suspend fun verifyParameters(grind: Int, motor: Int, feed: Int) {
        val values = serial {
            val stateData = readParameter(Characteristic.SYSTEM_STATE)
            val rawState = CrystalCodec.decode(stateData)
                ?: throw GrinderControllerException.ParameterDecodeFailed(Characteristic.SYSTEM_STATE)
            val state = GrinderSystemState.fromRawValue(rawState)
            if (!state.isKnownSafeIdle) throw GrinderControllerException.UnsafeParameterState(state)
            val servo = readParameterValue(Characteristic.SERVO_ANGLE)
            val motorRead = readParameterValue(Characteristic.MOTOR_RPM)
            val feedRead = readParameterValue(Characteristic.FEED_RPM)
            ParameterVerification(state, servo, motorRead, feedRead)
        }
        snapshotFlow.update { it.copy(state = values.state) }
        if (!servoMatches(grind, values.servo)) {
            throw GrinderControllerException.NotInPlace(Characteristic.SERVO_ANGLE, grind, values.servo)
        }
        if (values.motor != motor) {
            throw GrinderControllerException.NotInPlace(Characteristic.MOTOR_RPM, motor, values.motor)
        }
        if (values.feed != feed) {
            throw GrinderControllerException.NotInPlace(Characteristic.FEED_RPM, feed, values.feed)
        }
    }

    /**
     * Smart start only (`BOOT_SIGN=3`, ADR 0003). The idle precheck and start write share one serial
     * unit. If the write fails after an idle precheck, [snapshot] still publishes that freshly read
     * idle state before rethrowing (ADR 0014).
     */
    suspend fun start(onSmartStart: (suspend () -> Unit)? = null) {
        val smartStart = CrystalCodec.encode(BootCommand.SMART_START.rawValue)
        val outcome = serial {
            val stateData = readBeforeWrite(Characteristic.SYSTEM_STATE)
            val rawState = CrystalCodec.decode(stateData)
                ?: throw GrinderCommandException.NotWritten(
                    GrinderControllerException.SystemStateUnavailable,
                )
            val state = GrinderSystemState.fromRawValue(rawState)
            val writeError = if (state.isKnownSafeIdle) {
                // Register only after the fresh idle read, immediately before BOOT_SIGN=3.
                onSmartStart?.invoke()
                try {
                    transport.writeWithResponse(smartStart, Characteristic.BOOT_SIGN)
                    null
                } catch (error: Throwable) {
                    error
                }
            } else {
                null
            }
            state to writeError
        }
        snapshotFlow.update { it.copy(state = outcome.first) }
        outcome.second?.let {
            throw GrinderCommandException.WriteUnknown(GrinderCommandStep.SMART_START, it)
        }
        if (!outcome.first.isKnownSafeIdle) {
            throw GrinderCommandException.NotWritten(
                GrinderControllerException.UnsafeStartState(outcome.first),
            )
        }
    }

    /** Reads fresh SYS_STATE; writes BOOT_SIGN=4 only for known running, never MT_RPM=0. */
    suspend fun stop(onStopRequested: (suspend () -> Unit)? = null): StopOutcome {
        val stop = CrystalCodec.encode(BootCommand.STOP.rawValue)
        return serial {
            val stateData = readBeforeWrite(Characteristic.SYSTEM_STATE)
            val rawState = CrystalCodec.decode(stateData)
                ?: throw GrinderCommandException.NotWritten(
                    GrinderControllerException.SystemStateUnavailable,
                )
            when (val state = GrinderSystemState.fromRawValue(rawState)) {
                GrinderSystemState.Idle -> StopOutcome.AlreadyIdle
                GrinderSystemState.Grinding -> {
                    onStopRequested?.invoke()
                    writeUnknown(GrinderCommandStep.STOP, stop, Characteristic.BOOT_SIGN)
                    StopOutcome.StopWritten
                }
                is GrinderSystemState.Unknown -> throw GrinderCommandException.NotWritten(
                    GrinderControllerException.UnsafeStopState(state),
                )
            }
        }
    }

    private suspend fun <T> serial(block: suspend () -> T): T = mutex.withLock { block() }

    private suspend fun readOptionalInitial(
        characteristic: Characteristic,
        update: (GrinderSnapshot, Int) -> GrinderSnapshot,
    ) {
        try {
            val value = CrystalCodec.decode(transport.read(characteristic)) ?: return
            snapshotFlow.update { update(it, value) }
        } catch (error: Throwable) {
            diagnostics?.logSync(
                DiagnosticLog.Level.WARNING,
                "INIT",
                "optional read failed characteristic=${characteristic.name}: ${error.message}",
            )
        }
    }

    private data class ParameterVerification(
        val state: GrinderSystemState,
        val servo: Int,
        val motor: Int,
        val feed: Int,
    )

    private suspend fun readBeforeWrite(characteristic: Characteristic): ByteArray =
        try {
            transport.read(characteristic)
        } catch (error: Throwable) {
            throw GrinderCommandException.NotWritten(
                GrinderControllerException.ParameterTransportFailed(characteristic, error),
            )
        }

    private suspend fun readParameter(characteristic: Characteristic): ByteArray =
        try {
            transport.read(characteristic)
        } catch (error: Throwable) {
            throw GrinderControllerException.ParameterTransportFailed(characteristic, error)
        }

    private suspend fun readPreflightValue(characteristic: Characteristic): Int {
        val data = readBeforeWrite(characteristic)
        return CrystalCodec.decode(data)
            ?: throw GrinderCommandException.NotWritten(
                GrinderControllerException.ParameterDecodeFailed(characteristic),
            )
    }

    private suspend fun readParameterValue(characteristic: Characteristic): Int {
        val data = readParameter(characteristic)
        return CrystalCodec.decode(data)
            ?: throw GrinderControllerException.ParameterDecodeFailed(characteristic)
    }

    private suspend fun writeUnknown(
        step: GrinderCommandStep,
        data: ByteArray,
        characteristic: Characteristic,
    ) {
        try {
            transport.writeWithResponse(data, characteristic)
        } catch (error: Throwable) {
            throw GrinderCommandException.WriteUnknown(step, error)
        }
    }

    private fun validated(value: Int, characteristic: Characteristic): ByteArray {
        if (!CrystalGATT.validate(value, characteristic)) {
            throw GrinderControllerException.InvalidValue(value, characteristic)
        }
        return CrystalCodec.encode(value)
    }

    companion object {
        private fun servoMatches(expected: Int, actual: Int): Boolean =
            kotlin.math.abs(expected - actual) <= 1

        private fun parametersMatch(
            grind: Int,
            motor: Int,
            feed: Int,
            servo: Int,
            motorRead: Int,
            feedRead: Int,
        ): Boolean = servoMatches(grind, servo) && motorRead == motor && feedRead == feed
    }
}
