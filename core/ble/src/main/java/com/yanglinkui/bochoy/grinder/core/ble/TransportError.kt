package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic

/**
 * Transport-layer failures shared by the native Android BLE transport, the request router, and fakes.
 */
sealed class TransportException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    data object BluetoothUnavailable : TransportException("Bluetooth is unavailable or powered off")

    data object DeviceNotFound : TransportException("Device not found")

    data object MissingCrystalService :
        TransportException("Missing required CRYSTAL service ${CrystalGATT.SERVICE_UUID}")

    data class MissingCharacteristic(val uuid: String) :
        TransportException("Missing required characteristic $uuid")

    data object NotConnected : TransportException("Grinder is not connected")

    data object Disconnected : TransportException("Grinder disconnected")

    data object DuplicateRequest : TransportException("Duplicate GATT request")

    data object Timeout : TransportException("GATT operation timed out")

    data class PermissionDenied(val operation: String) :
        TransportException("Missing Bluetooth runtime permission for $operation")

    data class OperationFailed(
        val operation: String,
        val status: Int,
        override val cause: Throwable? = null,
    ) : TransportException("GATT $operation failed (status=$status)", cause)

    data class ScanFailed(val scanErrorCode: Int) :
        TransportException("BLE scan failed (errorCode=$scanErrorCode)")
}

/**
 * Controller-level safety and verification failures (DECISIONS.md §4).
 */
sealed class GrinderControllerException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    /** Invalid write rejected locally before touching the transport (PROTOCOL.md §4.3). */
    data class InvalidValue(
        val value: Int,
        val characteristic: Characteristic,
    ) : GrinderControllerException("Invalid value $value for ${characteristic.name}")

    /** Required SYS_STATE subscription failed; initialization must abort. */
    data class RequiredSubscriptionFailed(
        val characteristic: Characteristic,
        override val cause: Throwable? = null,
    ) : GrinderControllerException("Required subscription failed for ${characteristic.name}", cause)

    /** Active SYS_STATE read failed to produce a decodable 2-byte value. */
    data object SystemStateUnavailable :
        GrinderControllerException("SYS_STATE is unreadable or has an invalid payload length")

    /** Start interlock rejected: freshly read state was not known safe idle. */
    data class UnsafeStartState(val state: GrinderSystemState?) :
        GrinderControllerException("Unsafe start state: $state")

    /** Parameter push interlock rejected: freshly read state was not known safe idle. */
    data class UnsafeParameterState(val state: GrinderSystemState?) :
        GrinderControllerException("Unsafe parameter sync state: $state")

    /** Stop interlock rejected: only freshly read SYS_STATE=1 permits BOOT_SIGN=4. */
    data class UnsafeStopState(val state: GrinderSystemState?) :
        GrinderControllerException("Unsafe stop state: $state")

    /** A parameter read failed at the transport layer; no actual register value is inferred. */
    data class ParameterTransportFailed(
        val characteristic: Characteristic,
        override val cause: Throwable? = null,
    ) : GrinderControllerException("Parameter transport read failed for ${characteristic.name}", cause)

    /** A parameter read returned bytes that are not a two-byte big-endian UInt16. */
    data class ParameterDecodeFailed(val characteristic: Characteristic) :
        GrinderControllerException("Parameter decode failed for ${characteristic.name}")

    /** Final readback after real idle did not match the pushed snapshot (ADR 0014). */
    data class NotInPlace(
        val characteristic: Characteristic,
        val expected: Int,
        val actual: Int?,
    ) : GrinderControllerException(
        "Parameter not in place for ${characteristic.name}: expected=$expected actual=$actual"
    )
}

/** The last write whose response became unknown; recovery is read-only for this command. */
enum class GrinderCommandStep {
    TARGET_ANGLE,
    APPLY_ADJUSTMENT,
    MOTOR_RPM,
    FEED_RPM,
    SMART_START,
    STOP,
}

sealed class GrinderCommandException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** Failure before any write was attempted; the original command may be resumed conservatively. */
    data class NotWritten(val error: GrinderControllerException) :
        GrinderCommandException("Command not written: ${error.message}", error)

    /** A response was lost after entering a write; never automatically replay this command. */
    data class WriteUnknown(
        val step: GrinderCommandStep,
        override val cause: Throwable? = null,
    ) : GrinderCommandException("Write result unknown at $step", cause)
}

sealed interface ParameterPushOutcome {
    data class AlreadyInPlace(val state: GrinderSystemState) : ParameterPushOutcome
    data object AdjustmentStarted : ParameterPushOutcome
}

sealed interface StopOutcome {
    data object StopWritten : StopOutcome
    data object AlreadyIdle : StopOutcome
}
