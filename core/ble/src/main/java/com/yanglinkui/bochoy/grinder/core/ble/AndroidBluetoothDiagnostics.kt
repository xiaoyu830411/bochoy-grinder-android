package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic

/**
 * Synchronous diagnostic events for the native Android BLE transport.
 *
 * Every method is safe to invoke from binder callback threads ([DiagnosticLog.logSync]).
 */
internal class AndroidBluetoothDiagnostics(private val log: DiagnosticLog?) {

    fun bluetoothState(state: String, enabled: Boolean?) {
        write(DiagnosticLog.Level.INFO, "BLUETOOTH", "state=$state enabled=$enabled")
    }

    fun scanStarted() {
        write(DiagnosticLog.Level.INFO, "SCAN", "started services=all namePrefix=${CrystalGATT.DEVICE_NAME_PREFIX}")
    }

    fun scanFailed(error: Throwable) {
        write(DiagnosticLog.Level.ERROR, "SCAN", "failed error=${describe(error)}")
    }

    fun scanStopped() {
        write(DiagnosticLog.Level.INFO, "SCAN", "stopped")
    }

    fun discovered(id: String, name: String, rssi: Int) {
        write(DiagnosticLog.Level.INFO, "DISCOVERY", "device=$name id=$id rssi=$rssi")
    }

    fun rawDiscovered(id: String, name: String?, rssi: Int) {
        write(DiagnosticLog.Level.DEBUG, "DISCOVERY", "raw id=$id name=${name ?: "nil"} rssi=$rssi")
    }

    fun connectStarted(id: String) {
        write(DiagnosticLog.Level.INFO, "CONNECT", "started id=$id")
    }

    fun connectSucceeded(id: String) {
        write(DiagnosticLog.Level.INFO, "CONNECT", "succeeded id=$id")
    }

    fun connectFailed(id: String, error: Throwable?) {
        write(DiagnosticLog.Level.ERROR, "CONNECT", "failed id=$id error=${describe(error)}")
    }

    fun servicesStarted(id: String) {
        write(DiagnosticLog.Level.INFO, "SERVICES", "started id=$id service=${CrystalGATT.SERVICE_UUID}")
    }

    fun servicesFinished(id: String, services: List<String>, error: Throwable?) {
        val message = "id=$id services=${services.joinToString(separator = ",")}"
        if (error != null) {
            write(DiagnosticLog.Level.ERROR, "SERVICES", "failed $message error=${describe(error)}")
        } else {
            write(DiagnosticLog.Level.INFO, "SERVICES", "succeeded $message")
        }
    }

    fun characteristicsFinished(id: String, characteristics: List<String>, error: Throwable?) {
        val message = "id=$id characteristics=${characteristics.joinToString(separator = ",")}"
        if (error != null) {
            write(DiagnosticLog.Level.ERROR, "CHARACTERISTICS", "failed $message error=${describe(error)}")
        } else {
            write(DiagnosticLog.Level.INFO, "CHARACTERISTICS", "succeeded $message")
        }
    }

    fun validationFailed(id: String, reason: String) {
        write(DiagnosticLog.Level.ERROR, "VALIDATION", "failed id=$id reason=$reason")
    }

    fun optionalCharacteristicMissing(id: String, characteristic: Characteristic) {
        write(
            DiagnosticLog.Level.WARNING,
            "CHARACTERISTICS",
            "optionalMissing id=$id characteristic=$characteristic uuid=${characteristic.uuid}",
        )
    }

    fun disconnectRequested(id: String?) {
        write(DiagnosticLog.Level.INFO, "DISCONNECT", "requested device=${id ?: "none"}")
    }

    fun disconnected(id: String, error: Throwable?) {
        if (error != null) {
            write(DiagnosticLog.Level.ERROR, "DISCONNECT", "received id=$id error=${describe(error)}")
        } else {
            write(DiagnosticLog.Level.INFO, "DISCONNECT", "received id=$id error=none")
        }
    }

    fun gattCallback(
        operation: String,
        characteristic: Characteristic,
        data: ByteArray?,
        error: Throwable?,
    ) {
        val bytes = data?.let { BleDiagnosticFormat.hex(it) } ?: "none"
        val message = "operation=$operation characteristic=$characteristic uuid=${characteristic.uuid} bytes=$bytes"
        if (error != null) {
            write(DiagnosticLog.Level.ERROR, "GATT_CALLBACK", "failed $message error=${describe(error)}")
        } else {
            write(DiagnosticLog.Level.DEBUG, "GATT_CALLBACK", "received $message")
        }
    }

    fun permissionDenied(operation: String) {
        write(DiagnosticLog.Level.ERROR, "PERMISSION", "denied operation=$operation")
    }

    fun staleCallback(message: String) {
        write(DiagnosticLog.Level.DEBUG, "GATT_CALLBACK", "ignored stale $message")
    }

    private fun describe(error: Throwable?): String =
        error?.let { BleDiagnosticFormat.describeError(it) } ?: "unspecified"

    private fun write(level: DiagnosticLog.Level, category: String, message: String) {
        log?.logSync(level, category, message)
    }
}
