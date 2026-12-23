package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID

/** Real start/end summary emitted when the device enters and leaves a grinding session. */
data class SessionSummary(
    val origin: SessionOrigin,
    val manuallyStopped: Boolean,
    val startedAt: Long,
    val endedAt: Long,
)

/**
 * Builds [GrindRecord]s from actual sent snapshots (ADR 0004/0006/0007/0011/0012).
 *
 * Automatic records are never produced for physical-only sessions or runs containing a
 * physical step, nor when recording was disabled at the session's first app start.
 * Deferred-entry fields always start `null` (never prefilled from reference dose).
 */
object RecordFactory {
    data class ConfigContext(
        val configId: UUID? = null,
        val configName: String? = null,
        val drinkName: String? = null,
        val beanIds: List<UUID> = emptyList(),
        val beanNames: List<String> = emptyList(),
        val grinderName: String? = null,
        val referenceDoseGrams: Double? = null,
    ) {
        companion object {
            val Empty = ConfigContext()
        }
    }

    /** Single-step app session auto-record from the actual sent step snapshot. */
    fun makeAutoRecord(
        summary: SessionSummary,
        sentStep: GrindStep,
        context: ConfigContext,
        recordingEnabledAtStart: Boolean = true,
    ): GrindRecord? {
        if (!recordingEnabledAtStart || summary.origin != SessionOrigin.appInitiated) return null
        return GrindRecord(
            origin = RecordOrigin.appSession,
            manuallyStopped = summary.manuallyStopped,
            startedAt = summary.startedAt,
            endedAt = summary.endedAt,
            runStatus = RunStatus.complete,
            plannedStepCount = 1,
            stepSnapshots = emptyList(),
            configId = context.configId,
            configName = context.configName,
            drinkName = context.drinkName,
            beanIds = BeanLinks.dedupe(context.beanIds),
            beanNames = context.beanNames.toList(),
            grinderName = context.grinderName,
            grind = sentStep.grind,
            motor = sentStep.motor,
            feed = sentStep.feed,
            pending = true,
        )
    }

    /** Convenience overload when only [GrindParameters] are available. */
    fun makeRecord(
        summary: SessionSummary,
        parameters: GrindParameters,
        context: ConfigContext,
        recordingEnabledAtStart: Boolean = true,
    ): GrindRecord? = makeAutoRecord(
        summary = summary,
        sentStep = GrindStep.fromParameters(parameters, context.referenceDoseGrams),
        context = context,
        recordingEnabledAtStart = recordingEnabledAtStart,
    )

    /**
     * At most one aggregate record per multi-step run, using the actual executed step snapshots.
     * Returns `null` when there are zero completed snapshots, when recording was disabled at
     * the first app start, or when any executed step was started from the physical button.
     */
    fun makeMultiStepRecord(
        snapshots: List<RunStepSnapshot>,
        plannedStepCount: Int,
        status: RunStatus,
        context: ConfigContext,
        recordingEnabledAtFirstAppStart: Boolean = true,
    ): GrindRecord? {
        if (!recordingEnabledAtFirstAppStart || snapshots.isEmpty()) return null
        if (snapshots.any { it.origin != SessionOrigin.appInitiated }) return null
        if (plannedStepCount !in 1..GrindStepPlan.MAX_STEPS || snapshots.size > plannedStepCount) {
            throw DomainValidationException(
                DomainError.InvalidStepCount,
                "Invalid plannedStepCount=$plannedStepCount for ${snapshots.size} snapshots",
            )
        }
        val first = snapshots.first()
        val last = snapshots.last()
        return GrindRecord(
            origin = RecordOrigin.appSession,
            manuallyStopped = snapshots.any { it.manuallyStopped },
            startedAt = first.startedAt,
            endedAt = last.endedAt,
            runStatus = status,
            plannedStepCount = plannedStepCount,
            stepSnapshots = snapshots.toList(),
            configId = context.configId,
            configName = context.configName,
            drinkName = context.drinkName,
            beanIds = BeanLinks.dedupe(context.beanIds),
            beanNames = context.beanNames.toList(),
            grinderName = context.grinderName,
            grind = first.step.grind,
            motor = first.step.motor,
            feed = first.step.feed,
            pending = true,
        )
    }

    /**
     * Manual reconciliation record with user-edited parameters. Multi-step profiles are rejected
     * (`plannedStepCount != 1`). Manual records never carry a grinder name snapshot.
     */
    fun makeManualRecord(
        context: ConfigContext,
        parameters: GrindParameters,
        startedAt: Long,
        endedAt: Long,
        plannedStepCount: Int = 1,
        recordingEnabled: Boolean = true,
    ): GrindRecord? {
        if (!recordingEnabled || plannedStepCount != 1) return null
        return GrindRecord(
            origin = RecordOrigin.manualReconciliation,
            manuallyStopped = false,
            startedAt = startedAt,
            endedAt = endedAt,
            runStatus = RunStatus.complete,
            plannedStepCount = 1,
            stepSnapshots = emptyList(),
            configId = context.configId,
            configName = context.configName,
            drinkName = context.drinkName,
            beanIds = BeanLinks.dedupe(context.beanIds),
            beanNames = context.beanNames.toList(),
            grinderName = null,
            grind = parameters.grind,
            motor = parameters.motor,
            feed = parameters.feed,
            pending = true,
        )
    }

    /** Multi-step profiles are visible but disabled in the manual reconciliation picker. */
    fun canReconcileManually(profile: GrindProfile, recordingEnabled: Boolean): Boolean =
        recordingEnabled && profile.steps.size == GrindStepPlan.MIN_STEPS
}
