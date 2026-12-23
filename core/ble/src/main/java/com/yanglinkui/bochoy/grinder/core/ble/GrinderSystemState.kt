package com.yanglinkui.bochoy.grinder.core.ble

/**
 * CRYSTAL system state (`SYS_STATE`, PROTOCOL.md §6.1).
 *
 * Only 0 and 1 are defined by the protocol. Every other `uint16` maps to [Unknown] preserving its
 * raw value; it is never collapsed to [Idle]. Raw value 1 means the motor/burrs are running, which
 * may be either a grind session or a `BOOT_SIGN=5` parameter adjustment (ADR 0014).
 */
sealed interface GrinderSystemState {

    val rawValue: Int

    /** True only for known idle (raw 0); grinding and unknown states are never safe-idle. */
    val isKnownSafeIdle: Boolean
        get() = this == Idle

    data object Idle : GrinderSystemState {
        override val rawValue: Int get() = 0
        override fun toString(): String = "Idle"
    }

    data object Grinding : GrinderSystemState {
        override val rawValue: Int get() = 1
        override fun toString(): String = "Grinding"
    }

    @JvmInline
    value class Unknown(override val rawValue: Int) : GrinderSystemState {
        init {
            require(rawValue in 0..0xFFFF) { "SYS_STATE raw value out of UInt16 range: $rawValue" }
        }
    }

    companion object {
        fun fromRawValue(rawValue: Int): GrinderSystemState = when (rawValue) {
            0 -> Idle
            1 -> Grinding
            else -> Unknown(rawValue)
        }

        /** Decodes a notification or read payload; returns `null` when length is not 2 bytes. */
        fun fromBytes(data: ByteArray): GrinderSystemState? =
            CrystalCodec.decode(data)?.let(::fromRawValue)
    }
}
