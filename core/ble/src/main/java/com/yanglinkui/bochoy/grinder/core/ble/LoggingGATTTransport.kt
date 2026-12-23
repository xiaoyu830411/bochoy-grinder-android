package com.yanglinkui.bochoy.grinder.core.ble

import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import kotlinx.coroutines.flow.Flow

/**
 * Decorator that records every GATT read, write, and subscription change to [DiagnosticLog]
 * at the shared transport boundary used by both real and fake transports.
 */
class LoggingGATTTransport(
    private val delegate: GATTTransport,
    private val diagnostics: DiagnosticLog,
) : GATTTransport {

    override val notifications: Flow<GATTNotification>
        get() = delegate.notifications

    override suspend fun writeWithResponse(data: ByteArray, to: Characteristic) {
        val identity = "characteristic=${to.name} uuid=${to.uuid}"
        val hex = BleDiagnosticFormat.hex(data)
        diagnostics.logSync(DiagnosticLog.Level.DEBUG, "GATT_WRITE", "started $identity bytes=$hex")
        try {
            delegate.writeWithResponse(data, to)
            diagnostics.logSync(DiagnosticLog.Level.INFO, "GATT_WRITE", "succeeded $identity bytes=$hex")
        } catch (error: Throwable) {
            diagnostics.logSync(
                DiagnosticLog.Level.ERROR,
                "GATT_WRITE",
                "failed $identity bytes=$hex error=${BleDiagnosticFormat.describeError(error)}",
            )
            throw error
        }
    }

    override suspend fun read(characteristic: Characteristic): ByteArray {
        val identity = "characteristic=${characteristic.name} uuid=${characteristic.uuid}"
        diagnostics.logSync(DiagnosticLog.Level.DEBUG, "GATT_READ", "started $identity")
        try {
            val data = delegate.read(characteristic)
            diagnostics.logSync(
                DiagnosticLog.Level.INFO,
                "GATT_READ",
                "succeeded $identity bytes=${BleDiagnosticFormat.hex(data)}",
            )
            return data
        } catch (error: Throwable) {
            diagnostics.logSync(
                DiagnosticLog.Level.ERROR,
                "GATT_READ",
                "failed $identity error=${BleDiagnosticFormat.describeError(error)}",
            )
            throw error
        }
    }

    override suspend fun setNotify(enabled: Boolean, forCharacteristic: Characteristic) {
        val identity = "characteristic=${forCharacteristic.name} uuid=${forCharacteristic.uuid} enabled=$enabled"
        diagnostics.logSync(DiagnosticLog.Level.DEBUG, "GATT_NOTIFY", "started $identity")
        try {
            delegate.setNotify(enabled, forCharacteristic)
            diagnostics.logSync(DiagnosticLog.Level.INFO, "GATT_NOTIFY", "succeeded $identity")
        } catch (error: Throwable) {
            diagnostics.logSync(
                DiagnosticLog.Level.ERROR,
                "GATT_NOTIFY",
                "failed $identity error=${BleDiagnosticFormat.describeError(error)}",
            )
            throw error
        }
    }
}
