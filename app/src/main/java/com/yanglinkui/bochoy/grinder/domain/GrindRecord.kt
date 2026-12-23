package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Origin of a persisted [GrindRecord]. */
@Serializable
enum class RecordOrigin(val rawValue: String) {
    @SerialName("appSession") appSession("appSession"),
    @SerialName("physicalSession") physicalSession("physicalSession"),
    @SerialName("manualReconciliation") manualReconciliation("manualReconciliation"),
}

/** How an individual grind segment was started on the device. */
@Serializable
enum class SessionOrigin(val rawValue: String) {
    @SerialName("appInitiated") appInitiated("appInitiated"),
    @SerialName("physicalButton") physicalButton("physicalButton"),
}

/** Whether all planned steps completed or the run ended early. */
@Serializable
enum class RunStatus(val rawValue: String) {
    @SerialName("complete") complete("complete"),
    @SerialName("incomplete") incomplete("incomplete"),
}

/**
 * Immutable snapshot of one actually executed step in a multi-step run.
 *
 * @param step Actual sent parameters and per-step reference dose at execution time.
 * @param startedAt Real device grinding start in UTC epoch milliseconds.
 * @param endedAt Real return to idle in UTC epoch milliseconds.
 */
@Serializable
data class RunStepSnapshot(
    val step: GrindStep,
    val startedAt: Long,
    val endedAt: Long,
    val origin: SessionOrigin,
    val manuallyStopped: Boolean,
) {
    init {
        require(endedAt >= startedAt) { "endedAt must be >= startedAt" }
    }
}

/**
 * A grind history record with complete source-entity-independent snapshots.
 *
 * Deleting the source drink, bean, profile, or grinder never mutates or deletes records.
 *
 * @param id Local record identity ([UUID]).
 * @param startedAt Real run start in UTC epoch milliseconds (first actual step start).
 * @param endedAt Real run end in UTC epoch milliseconds (last actual step return to idle).
 * @param plannedStepCount Total planned steps for the run (1 for single-step runs).
 * @param stepSnapshots Actually executed steps in order; unstarted steps only count in
 *   [plannedStepCount]. Single-step records may leave this empty and use [grind]/[motor]/[feed].
 * @param configId Snapshot reference only; not a foreign key and never cascades.
 * @param beanIds Order-preserving snapshot of linked bean IDs (iOS `bagIds`).
 * @param beanNames Order-preserving snapshot of linked bean names (iOS `bagNames`).
 * @param grinderName Snapshot of grinder name; `null` for manual reconciliation records.
 * @param grind First/actual sent grind parameter snapshot.
 * @param motor Actual sent motor parameter snapshot.
 * @param feed Actual sent feed parameter snapshot.
 * @param beanWeight Actual measured input weight; left `null` until filled by the user.
 * @param groundWeight Actual measured output weight; left `null` until filled by the user.
 * @param rating Optional record-level 1..5 star rating.
 * @param pending `true` until rating, liquidWeight, brewTime, or non-empty notes is present.
 *   Bean/ground weight and temperature/humidity never clear [pending].
 */
data class GrindRecord(
    val id: UUID = UUID.randomUUID(),
    val origin: RecordOrigin,
    val manuallyStopped: Boolean = false,
    val startedAt: Long,
    val endedAt: Long,
    val runStatus: RunStatus = RunStatus.complete,
    val plannedStepCount: Int = 1,
    val stepSnapshots: List<RunStepSnapshot> = emptyList(),
    val configId: UUID? = null,
    val configName: String? = null,
    val drinkName: String? = null,
    val beanIds: List<UUID> = emptyList(),
    val beanNames: List<String> = emptyList(),
    val grinderName: String? = null,
    val grind: Int? = null,
    val motor: Int? = null,
    val feed: Int? = null,
    val beanWeight: Double? = null,
    val groundWeight: Double? = null,
    val temperature: Double? = null,
    val humidity: Double? = null,
    val liquidWeight: Double? = null,
    val brewTime: Double? = null,
    val rating: Int? = null,
    val notes: String? = null,
    val pending: Boolean = true,
) {
    init {
        if (startedAt < 0 || endedAt < startedAt) {
            throw DomainValidationException(
                DomainError.InvalidTimestamp,
                "Require 0 <= startedAt <= endedAt, was $startedAt..$endedAt",
            )
        }
        if (plannedStepCount < 1 || stepSnapshots.size > plannedStepCount) {
            throw DomainValidationException(
                DomainError.InvalidStepCount,
                "Require 1 <= snapshots.size <= plannedStepCount",
            )
        }
        BeanRules.requireValidOverall(rating)
    }

    val executedStepCount: Int get() = stepSnapshots.size

    /** Pending clears ONLY when rating, liquidWeight, brewTime, or non-empty notes is present. */
    fun isAnnotated(): Boolean =
        rating != null || liquidWeight != null || brewTime != null || !notes.isNullOrEmpty()

    fun recomputePending(): GrindRecord = copy(pending = !isAnnotated())
}

/** Computes "current effective" per profile from the latest [GrindRecord.startedAt]. */
object RecordCurrency {
    fun currentIds(records: List<GrindRecord>): Set<UUID> =
        currentByConfig(records).values.toSet()

    /** Returns `configId -> latest recordId`; records without a [GrindRecord.configId] are ignored. */
    fun currentByConfig(records: List<GrindRecord>): Map<UUID, UUID> {
        val latest = HashMap<UUID, GrindRecord>()
        for (record in records) {
            val configId = record.configId ?: continue
            val existing = latest[configId]
            if (existing == null || record.startedAt > existing.startedAt) {
                latest[configId] = record
            }
        }
        return latest.mapValues { (_, record) -> record.id }
    }
}

enum class RecordListFilter {
    all,
    pending,
    ;

    fun apply(records: List<GrindRecord>): List<GrindRecord> = when (this) {
        all -> records
        pending -> records.filter { it.pending }
    }
}

/** Fixed 5-star card display: filled stars for `1..rating`, light-gray stars for the rest. */
object RecordRatingStars {
    fun stars(rating: Int): List<Boolean> = (1..5).map { star -> star <= rating }
}
