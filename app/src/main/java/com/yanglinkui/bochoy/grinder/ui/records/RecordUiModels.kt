package com.yanglinkui.bochoy.grinder.ui.records

import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RecordCurrency
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.domain.RecordListFilter
import com.yanglinkui.bochoy.grinder.domain.RecordRatingStars
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** Badge kinds shown on record cards and record detail (detail intentionally never shows [Pending]). */
enum class RecordBadge {
    Incomplete,
    Pending,
    Current,
    Complete,
}

data class RecordFilterCounts(
    val all: Int,
    val pending: Int,
)

fun recordFilterCounts(records: List<GrindRecord>): RecordFilterCounts =
    RecordFilterCounts(all = records.size, pending = records.count { it.pending })

fun visibleRecordsForFilter(
    records: List<GrindRecord>,
    filter: RecordListFilter,
): List<GrindRecord> = filter.apply(records)

/** Pure card presentation model matching iOS `RecordCard`. */
data class RecordCardPresentation(
    val drinkTitle: String?,
    val subtitle: String,
    val primaryGrind: String?,
    val secondaryParams: String?,
    val plannedStepCount: Int?,
    val executedStepCount: Int,
    val badges: List<RecordBadge>,
    val ratingStars: List<Boolean>?,
)

fun presentRecordCard(
    record: GrindRecord,
    isCurrent: Boolean,
    manuallyStoppedLabel: String,
): RecordCardPresentation {
    val badges = buildList {
        if (record.runStatus == RunStatus.incomplete) add(RecordBadge.Incomplete)
        if (record.pending) add(RecordBadge.Pending) else if (isCurrent) add(RecordBadge.Current)
    }
    val subtitleParts = buildList {
        record.configName?.let { add(it) }
        addAll(record.beanNames)
        if (record.manuallyStopped) add(manuallyStoppedLabel)
    }
    val hasParams = record.grind != null && record.motor != null && record.feed != null
    return RecordCardPresentation(
        drinkTitle = record.drinkName,
        subtitle = subtitleParts.joinToString(" · "),
        primaryGrind = if (hasParams) record.grind.toString() else null,
        secondaryParams = if (hasParams) "· ${record.motor} · ${record.feed}" else null,
        plannedStepCount = record.plannedStepCount.takeIf { it > 1 },
        executedStepCount = record.stepSnapshots.size,
        badges = badges,
        ratingStars = record.rating?.let { RecordRatingStars.stars(it) },
    )
}

/** Pure detail header presentation. Explicit Android decision: no pending badge in detail. */
data class RecordDetailPresentation(
    val drinkTitle: String?,
    val beanNamesLine: String?,
    val configAndGrinderLine: String?,
    val badges: List<RecordBadge>,
    val executedSteps: Int?,
    val plannedSteps: Int?,
    val showSingleStepParams: Boolean,
)

fun presentRecordDetail(
    record: GrindRecord,
    allRecords: List<GrindRecord>,
): RecordDetailPresentation {
    val isCurrent = record.id in RecordCurrency.currentIds(allRecords)
    val isMultiStep = record.plannedStepCount > 1
    val badges = buildList {
        if (isMultiStep) {
            add(if (record.runStatus == RunStatus.incomplete) RecordBadge.Incomplete else RecordBadge.Complete)
        }
        if (isCurrent) add(RecordBadge.Current)
    }
    return RecordDetailPresentation(
        drinkTitle = record.drinkName,
        beanNamesLine = record.beanNames.takeIf { it.isNotEmpty() }?.joinToString(" · "),
        configAndGrinderLine = listOfNotNull(record.configName, record.grinderName)
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() },
        badges = badges,
        executedSteps = if (isMultiStep) record.stepSnapshots.size else null,
        plannedSteps = if (isMultiStep) record.plannedStepCount else null,
        showSingleStepParams = !isMultiStep &&
            record.grind != null && record.motor != null && record.feed != null,
    )
}

/** Result of parsing an optional numeric capture field (blank stays `null`, never guessed). */
sealed interface OptionalNumber {
    data object Blank : OptionalNumber
    data class Valid(val value: Double) : OptionalNumber
    data object Invalid : OptionalNumber
}

fun parseOptionalNumber(raw: String, min: Double = 0.0, max: Double? = null): OptionalNumber {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return OptionalNumber.Blank
    val normalized = if (trimmed.count { it == ',' } == 1 && '.' !in trimmed) {
        trimmed.replace(',', '.')
    } else {
        trimmed
    }
    val value = normalized.toDoubleOrNull() ?: return OptionalNumber.Invalid
    if (!value.isFinite() || value < min || (max != null && value > max)) return OptionalNumber.Invalid
    return OptionalNumber.Valid(value)
}

/** Formats a nullable Double for text fields: blank for null, no trailing `.0` for whole numbers. */
fun formatOptionalNumber(value: Double?): String {
    if (value == null || !value.isFinite()) return ""
    if (value == value.toLong().toDouble() && abs(value) < 1e15) return value.toLong().toString()
    return value.toString()
}

/** Formats per-step reference dose in grams (iOS `%g g`, blank dose -> em dash). */
fun formatDoseGrams(doseGrams: Double?): String =
    if (doseGrams == null || !doseGrams.isFinite()) "—" else "${formatOptionalNumber(doseGrams)} g"

fun elapsedSeconds(startedAt: Long, endedAt: Long): Int =
    ((endedAt - startedAt).coerceAtLeast(0L) / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

/** 2×2 quick-capture field draft (bean weight, ground weight, temperature, humidity). */
data class QuickCaptureDraft(
    val beanWeight: String = "",
    val groundWeight: String = "",
    val temperature: String = "",
    val humidity: String = "",
) {
    val parsedBeanWeight: OptionalNumber get() = parseOptionalNumber(beanWeight, 0.0)
    val parsedGroundWeight: OptionalNumber get() = parseOptionalNumber(groundWeight, 0.0)
    val parsedTemperature: OptionalNumber get() = parseOptionalNumber(temperature, -100.0)
    val parsedHumidity: OptionalNumber get() = parseOptionalNumber(humidity, 0.0, 100.0)

    val isValid: Boolean
        get() = parsedBeanWeight !is OptionalNumber.Invalid &&
            parsedGroundWeight !is OptionalNumber.Invalid &&
            parsedTemperature !is OptionalNumber.Invalid &&
            parsedHumidity !is OptionalNumber.Invalid

    fun valuesOrNull(): QuickCaptureValues? {
        if (!isValid) return null
        return QuickCaptureValues(
            beanWeight = (parsedBeanWeight as? OptionalNumber.Valid)?.value,
            groundWeight = (parsedGroundWeight as? OptionalNumber.Valid)?.value,
            temperature = (parsedTemperature as? OptionalNumber.Valid)?.value,
            humidity = (parsedHumidity as? OptionalNumber.Valid)?.value,
        )
    }

    companion object {
        const val AUTO_SAVE_SECONDS = 10

        fun from(record: GrindRecord): QuickCaptureDraft = QuickCaptureDraft(
            beanWeight = formatOptionalNumber(record.beanWeight),
            groundWeight = formatOptionalNumber(record.groundWeight),
            temperature = formatOptionalNumber(record.temperature),
            humidity = formatOptionalNumber(record.humidity),
        )
    }
}

data class QuickCaptureValues(
    val beanWeight: Double?,
    val groundWeight: Double?,
    val temperature: Double?,
    val humidity: Double?,
)

/** Pure 10-second inactivity countdown state machine (iOS `QuickCaptureView`). */
class QuickCaptureCountdown(
    val totalSeconds: Int = QuickCaptureDraft.AUTO_SAVE_SECONDS,
) {
    init {
        require(totalSeconds > 0) { "totalSeconds must be > 0" }
    }

    var remainingSeconds: Int = totalSeconds
        private set
    private var elapsedSinceInteraction: Int = 0

    val isExpired: Boolean get() = elapsedSinceInteraction >= totalSeconds

    fun onInteraction() {
        elapsedSinceInteraction = 0
        remainingSeconds = totalSeconds
    }

    /** Advances the countdown by [seconds]; returns `true` once when auto-save should fire. */
    fun tick(seconds: Int = 1): Boolean {
        if (isExpired) return false
        elapsedSinceInteraction += seconds.coerceAtLeast(0)
        remainingSeconds = (totalSeconds - elapsedSinceInteraction).coerceAtLeast(0)
        return isExpired
    }
}

/** Full record detail edit draft; applying it recomputes [GrindRecord.pending] via the domain rule. */
data class RecordEditDraft(
    val fieldData: QuickCaptureDraft,
    val rating: Int?,
    val liquidWeight: String,
    val brewTime: String,
    val notes: String,
) {
    val parsedLiquidWeight: OptionalNumber get() = parseOptionalNumber(liquidWeight, 0.0)
    val parsedBrewTime: OptionalNumber get() = parseOptionalNumber(brewTime, 0.0)

    val isValid: Boolean
        get() = fieldData.isValid &&
            parsedLiquidWeight !is OptionalNumber.Invalid &&
            parsedBrewTime !is OptionalNumber.Invalid &&
            (rating == null || rating in 1..5)

    fun applyTo(record: GrindRecord): GrindRecord? {
        if (!isValid) return null
        val capture = fieldData.valuesOrNull() ?: return null
        return record.copy(
            beanWeight = capture.beanWeight,
            groundWeight = capture.groundWeight,
            temperature = capture.temperature,
            humidity = capture.humidity,
            rating = rating,
            liquidWeight = (parsedLiquidWeight as? OptionalNumber.Valid)?.value,
            brewTime = (parsedBrewTime as? OptionalNumber.Valid)?.value,
            notes = notes.ifEmpty { null },
        ).recomputePending()
    }

    companion object {
        fun from(record: GrindRecord): RecordEditDraft = RecordEditDraft(
            fieldData = QuickCaptureDraft.from(record),
            rating = record.rating,
            liquidWeight = formatOptionalNumber(record.liquidWeight),
            brewTime = formatOptionalNumber(record.brewTime),
            notes = record.notes.orEmpty(),
        )
    }
}

/** Manual reconciliation draft: single-step profiles only when recording is enabled. */
data class ReconcileDraft(
    val selectedDrinkId: UUID? = null,
    val selectedProfile: GrindProfile? = null,
    val grindText: String = GrindStep.DEFAULT_GRIND.toString(),
    val motorText: String = GrindStep.DEFAULT_MOTOR.toString(),
    val feedText: String = GrindStep.DEFAULT_FEED.toString(),
    val startedAt: Long = System.currentTimeMillis() - 60_000L,
    val endedAt: Long = startedAt + 60_000L,
) {
    /** Changing drink clears the selected profile (iOS `onChange(of: drink)`). */
    fun selectDrink(drinkId: UUID?): ReconcileDraft =
        copy(selectedDrinkId = drinkId, selectedProfile = null)

    /** Multi-step profiles or disabled recording are rejected at the draft boundary. */
    fun selectProfile(profile: GrindProfile?, recordingEnabled: Boolean): ReconcileDraft {
        if (profile == null) return copy(selectedProfile = null)
        if (!RecordFactory.canReconcileManually(profile, recordingEnabled)) return this
        return copy(
            selectedProfile = profile,
            grindText = profile.grind.toString(),
            motorText = profile.motor.toString(),
            feedText = profile.feed.toString(),
        )
    }

    fun stepGrind(delta: Int): ReconcileDraft =
        copy(grindText = stepParameterValue(grindText, delta, GrindParameters.GRIND_RANGE).toString())

    fun stepMotor(delta: Int): ReconcileDraft =
        copy(motorText = stepParameterValue(motorText, delta, GrindParameters.MOTOR_RANGE).toString())

    fun stepFeed(delta: Int): ReconcileDraft =
        copy(feedText = stepParameterValue(feedText, delta, GrindParameters.FEED_RANGE).toString())

    val parsedGrind: Int? get() = parseParameterInt(grindText, GrindParameters.GRIND_RANGE)
    val parsedMotor: Int? get() = parseParameterInt(motorText, GrindParameters.MOTOR_RANGE)
    val parsedFeed: Int? get() = parseParameterInt(feedText, GrindParameters.FEED_RANGE)

    val parametersOrNull: GrindParameters?
        get() {
            val g = parsedGrind ?: return null
            val m = parsedMotor ?: return null
            val f = parsedFeed ?: return null
            return GrindParameters(g, m, f)
        }

    val isTimestampValid: Boolean get() = startedAt >= 0L && endedAt >= startedAt
    val durationSeconds: Long get() = (endedAt - startedAt).coerceAtLeast(0L) / 1000L

    fun canSave(recordingEnabled: Boolean): Boolean {
        val profile = selectedProfile ?: return false
        return recordingEnabled &&
            selectedDrinkId != null &&
            RecordFactory.canReconcileManually(profile, recordingEnabled) &&
            parametersOrNull != null &&
            isTimestampValid
    }

    companion object {
        fun parseParameterInt(raw: String, range: IntRange): Int? {
            val value = raw.trim().toIntOrNull() ?: return null
            return if (value in range) value else null
        }

        fun stepParameterValue(raw: String, delta: Int, range: IntRange): Int {
            val current = raw.trim().toIntOrNull() ?: range.first
            return (current + delta).coerceIn(range.first, range.last)
        }
    }
}

/** Locale-aware timestamp formatting matching iOS `.dateTime.month().day().hour().minute()` etc. */
object RecordTimeFormat {
    fun monthDayTime(
        epochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val dateTime = Instant.ofEpochMilli(epochMs).atZone(zone)
        val datePart = if (locale.language == "zh") {
            dateTime.format(DateTimeFormatter.ofPattern("M月d日", locale))
        } else {
            dateTime.format(DateTimeFormatter.ofPattern("MMM d", locale))
        }
        val timePart = dateTime.format(
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale),
        )
        return "$datePart $timePart"
    }

    fun hourMinuteSecond(
        epochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = Instant.ofEpochMilli(epochMs).atZone(zone)
        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withLocale(locale))

    fun fullDateTime(
        epochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = Instant.ofEpochMilli(epochMs).atZone(zone)
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale))
}

/** Visible profiles for the selected drink, preserving multi-step entries so the UI can disable them. */
fun reconcileProfilesForDrink(
    profiles: List<GrindProfile>,
    drinkId: UUID?,
): List<GrindProfile> =
    if (drinkId == null) emptyList() else profiles.filter { it.drinkId == drinkId }

fun hasMultiStepProfile(profilesForDrink: List<GrindProfile>): Boolean =
    profilesForDrink.any { it.steps.size > GrindStepPlan.MIN_STEPS }
