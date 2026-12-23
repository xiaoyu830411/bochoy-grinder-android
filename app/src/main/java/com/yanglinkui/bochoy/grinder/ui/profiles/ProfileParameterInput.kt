package com.yanglinkui.bochoy.grinder.ui.profiles

import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.ReferenceDose
import java.math.BigDecimal
import java.util.UUID

/** Pure text/range helpers for device-native grind parameters and nullable reference dose. */
object ProfileParameterInput {

    /** Keeps only ASCII digits so device-native integer scales never show grouping separators. */
    fun filterDeviceParameterInput(raw: String, maxDigits: Int = 7): String =
        raw.filter { it in '0'..'9' }.take(maxDigits)

    /** Parses an in-progress device parameter edit; null when blank. Values above Int range clamp. */
    fun parseDeviceParameter(raw: String, range: IntRange): Int? {
        val digits = raw.trim()
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return null
        val parsed = digits.toLongOrNull() ?: return range.last
        return parsed.coerceIn(range.first.toLong(), range.last.toLong()).toInt()
    }

    /** Commits an edit on focus loss / IME done; blank or invalid input restores [previous]. */
    fun commitDeviceParameter(raw: String, previous: Int, range: IntRange): Int {
        val clampedPrevious = previous.coerceIn(range.first, range.last)
        return parseDeviceParameter(raw, range) ?: clampedPrevious
    }

    fun stepDeviceParameter(current: Int, delta: Int, range: IntRange): Int =
        (current.toLong() + delta).coerceIn(range.first.toLong(), range.last.toLong()).toInt()

    fun formatDeviceParameter(value: Int): String = value.toString()

    /**
     * Allows digits with at most one decimal separator ('.' or ',', normalized to '.').
     * Blank is allowed and means an explicit null dose.
     */
    fun filterDoseInput(raw: String, maxLength: Int = 9): String {
        val normalized = raw.replace(',', '.')
        val firstDot = normalized.indexOf('.')
        val filtered = buildString {
            for ((index, ch) in normalized.withIndex()) {
                when {
                    ch in '0'..'9' -> append(ch)
                    ch == '.' && index == firstDot -> append(ch)
                }
            }
        }
        return filtered.take(maxLength)
    }

    /** Blank or a lone decimal separator maps to null; otherwise parses a finite Double. */
    fun parseDoseOrNull(raw: String): Double? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == ".") return null
        return trimmed.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    fun isDoseInputValid(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == ".") return true
        return parseDoseOrNull(trimmed) != null
    }

    /** Normalizes a parsed dose to 1..100 on explicit save/push; blank remains null. */
    fun normalizedDoseOrNull(raw: String): Double? =
        ReferenceDose.normalizeOrNull(parseDoseOrNull(raw))

    fun formatDose(grams: Double?): String {
        if (grams == null || !grams.isFinite()) return ""
        val decimal = BigDecimal.valueOf(grams).stripTrailingZeros()
        return decimal.toPlainString()
    }

    fun isWithinDoseRange(raw: String): Boolean {
        val parsed = parseDoseOrNull(raw) ?: return true
        return parsed in ReferenceDose.MIN_GRAMS..ReferenceDose.MAX_GRAMS
    }

    fun grindRange(): IntRange = GrindParameters.GRIND_RANGE
    fun motorRange(): IntRange = GrindParameters.MOTOR_RANGE
    fun feedRange(): IntRange = GrindParameters.FEED_RANGE
}

/** Ordered bean names linked to a profile; UI supplies the localized "No beans linked" fallback. */
fun profileBeanNames(beanIds: List<UUID>, beans: List<Bean>): List<String> {
    if (beanIds.isEmpty() || beans.isEmpty()) return emptyList()
    val byId = beans.associateBy { it.id }
    return beanIds.mapNotNull { byId[it]?.name }
}
