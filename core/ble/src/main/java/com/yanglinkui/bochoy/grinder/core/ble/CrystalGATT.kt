package com.yanglinkui.bochoy.grinder.core.ble

import android.os.ParcelUuid
import java.util.Locale
import java.util.UUID

/**
 * A single native-scale parameter set for one grind step (DECISIONS.md §3, ADR 0005).
 *
 * Values are raw device integers, never physical units: grind 0..1500, motor 0..1500, feed 0..150.
 */
data class GrindParameters(
    val grind: Int,
    val motor: Int,
    val feed: Int,
) {
    fun isValid(): Boolean =
        CrystalGATT.validate(grind, CrystalGATT.Characteristic.TARGET_ANGLE) &&
            CrystalGATT.validate(motor, CrystalGATT.Characteristic.MOTOR_RPM) &&
            CrystalGATT.validate(feed, CrystalGATT.Characteristic.FEED_RPM)
}

/**
 * CRYSTAL GATT layout and write validation (PROTOCOL.md §3, §5, §10.7).
 */
object CrystalGATT {

    const val SERVICE_UUID: String = "7fa2d10c-12f3-4b9e-9d77-1a9b65432100"
    const val DEVICE_NAME_PREFIX: String = "CRYSTAL-"

    val SERVICE_UUID_OBJ: UUID = UUID.fromString(SERVICE_UUID)

    val SERVICE_PARCEL_UUID: ParcelUuid
        get() = ParcelUuid.fromString(SERVICE_UUID)

    /** Standard Client Characteristic Configuration descriptor (0x2902). */
    val CCC_DESCRIPTOR_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    enum class Characteristic(
        val uuid: String,
        val validRange: IntRange?,
        val isWritable: Boolean,
    ) {
        MOTOR_RPM("7fa2d10c-12f3-4b9e-9d77-1a9b65432101", 0..1500, isWritable = true),
        FEED_RPM("7fa2d10c-12f3-4b9e-9d77-1a9b65432102", 0..150, isWritable = true),
        BOOT_SIGN("7fa2d10c-12f3-4b9e-9d77-1a9b65432103", null, isWritable = true),
        SYSTEM_STATE("7fa2d10c-12f3-4b9e-9d77-1a9b65432104", null, isWritable = false),
        SERVO_ANGLE("7fa2d10c-12f3-4b9e-9d77-1a9b65432105", 0..1500, isWritable = false),
        TARGET_ANGLE("7fa2d10c-12f3-4b9e-9d77-1a9b65432106", 0..1500, isWritable = true);

        fun toParcelUuid(): ParcelUuid = toUuid().let { ParcelUuid.fromString(it.toString()) }
        fun toUuid(): UUID = UUID.fromString(uuid)

        companion object {
            private val byUuid: Map<String, Characteristic> = entries.associateBy { it.uuid }

            /** Case-insensitive reverse lookup from a GATT callback UUID string. */
            fun fromUuid(uuidString: String): Characteristic? =
                byUuid[uuidString.lowercase(Locale.ROOT)]
        }
    }

    /** Only SYS_STATE is mandatory for connection (DECISIONS.md §4). */
    val REQUIRED_CHARACTERISTICS: List<Characteristic> = listOf(Characteristic.SYSTEM_STATE)

    /** Required subscription failure aborts connection initialization (PROTOCOL.md §3.1). */
    val REQUIRED_SUBSCRIPTIONS: List<Characteristic> = listOf(Characteristic.SYSTEM_STATE)

    /** Optional subscriptions are attempted in this stable order; failures are logged and tolerated. */
    val OPTIONAL_SUBSCRIPTIONS: List<Characteristic> = listOf(
        Characteristic.SERVO_ANGLE,
        Characteristic.MOTOR_RPM,
        Characteristic.TARGET_ANGLE,
        Characteristic.FEED_RPM,
    )

    /**
     * Defined BOOT_SIGN commands (PROTOCOL.md §5.1). Reserved values (0, 6..10) cannot be constructed.
     * App-level start exposes only [SMART_START] (ADR 0003); [MANUAL_START] and [TIMED_START] are
     * modelled for protocol completeness and are never sent by [GrinderController].
     */
    enum class BootCommand(val rawValue: Int) {
        MANUAL_START(1),
        TIMED_START(2),
        SMART_START(3),
        STOP(4),
        APPLY_TARGET(5);

        companion object {
            private val byValue: Map<Int, BootCommand> = entries.associateBy { it.rawValue }
            fun fromRawValue(value: Int): BootCommand? = byValue[value]
        }
    }

    /**
     * Client-side pre-write validation (§4.3). Never write SYS_STATE or SERVO_ANGLE even if firmware
     * advertises the WRITE property; BOOT_SIGN accepts only defined commands 1..5.
     */
    fun validate(value: Int, characteristic: Characteristic): Boolean {
        if (!characteristic.isWritable) return false
        if (characteristic == Characteristic.BOOT_SIGN) {
            return BootCommand.fromRawValue(value) != null
        }
        val range = characteristic.validRange ?: return false
        return value in range
    }
}
