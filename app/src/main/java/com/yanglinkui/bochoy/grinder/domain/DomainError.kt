package com.yanglinkui.bochoy.grinder.domain

/**
 * Machine-readable domain validation failures so UI can map them to localized resources
 * without coupling the domain layer to Android resources.
 */
enum class DomainError {
    BlankName,
    NameTooLong,
    DuplicateDrinkName,
    DuplicateGrinderAddress,
    MissingReference,
    InvalidGrind,
    InvalidMotor,
    InvalidFeed,
    InvalidStepCount,
    InvalidDose,
    InvalidRating,
    InvalidTimestamp,
    InvalidTransportAddress,
    InvalidDefaultReplacement,
}

/** Thrown when a write or model construction violates a domain invariant. */
class DomainValidationException(
    val error: DomainError,
    message: String,
) : IllegalArgumentException(message)

/** Shared name rules: trim leading/trailing whitespace and require a non-blank result. */
object NameRules {
    fun requireTrimmedName(raw: String, maxCodePoints: Int? = null): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            throw DomainValidationException(DomainError.BlankName, "Name must not be blank")
        }
        if (maxCodePoints != null && trimmed.codePointCount(0, trimmed.length) > maxCodePoints) {
            throw DomainValidationException(
                DomainError.NameTooLong,
                "Name must be at most $maxCodePoints characters",
            )
        }
        return trimmed
    }

    /** Counts Unicode code points (so supplementary characters such as emoji count as one). */
    fun codePointCount(value: String): Int = value.codePointCount(0, value.length)

    /** Truncates to at most [maxCodePoints] code points without splitting surrogate pairs. */
    fun limitCodePoints(value: String, maxCodePoints: Int): String {
        require(maxCodePoints >= 0) { "maxCodePoints must be >= 0" }
        if (value.codePointCount(0, value.length) <= maxCodePoints) return value
        val endIndex = value.offsetByCodePoints(0, maxCodePoints)
        return value.substring(0, endIndex)
    }
}
