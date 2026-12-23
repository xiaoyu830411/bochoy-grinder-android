package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import kotlinx.serialization.Serializable

/**
 * The three device-native integer scales (DECISIONS §3 / ADR 0005).
 * No physical-unit conversion and no BLE or local countdown time parameter exists.
 */
@Serializable
data class GrindParameters(
    val grind: Int,
    val motor: Int,
    val feed: Int,
) {
    init {
        validate(grind, motor, feed)
    }

    companion object {
        val GRIND_RANGE = 0..1500
        val MOTOR_RANGE = 0..1500
        val FEED_RANGE = 0..150

        fun validate(grind: Int, motor: Int, feed: Int) {
            if (grind !in GRIND_RANGE) {
                throw DomainValidationException(
                    DomainError.InvalidGrind,
                    "grind must be in $GRIND_RANGE, was $grind",
                )
            }
            if (motor !in MOTOR_RANGE) {
                throw DomainValidationException(
                    DomainError.InvalidMotor,
                    "motor must be in $MOTOR_RANGE, was $motor",
                )
            }
            if (feed !in FEED_RANGE) {
                throw DomainValidationException(
                    DomainError.InvalidFeed,
                    "feed must be in $FEED_RANGE, was $feed",
                )
            }
        }
    }
}

/** Per-step reference dose in grams; never sent over BLE and never prefilled into records. */
object ReferenceDose {
    const val MIN_GRAMS = 1.0
    const val MAX_GRAMS = 100.0

    fun normalize(grams: Double): Double {
        if (!grams.isFinite()) {
            throw DomainValidationException(DomainError.InvalidDose, "doseGrams must be finite")
        }
        return grams.coerceIn(MIN_GRAMS, MAX_GRAMS)
    }

    fun normalizeOrNull(grams: Double?): Double? = grams?.let { normalize(it) }
}

/**
 * One ordered grind step.
 *
 * @param grind Device-native scale 0..1500.
 * @param motor Device-native scale 0..1500.
 * @param feed Device-native scale 0..150.
 * @param doseGrams Optional reference dose. `null` is an explicit blank and survives
 *   save/reload as `null`; non-null values are normalized to 1..100 on save/push.
 */
@Serializable
data class GrindStep(
    val grind: Int,
    val motor: Int,
    val feed: Int,
    val doseGrams: Double? = null,
) {
    init {
        GrindParameters.validate(grind, motor, feed)
        if (doseGrams != null && !doseGrams.isFinite()) {
            throw DomainValidationException(DomainError.InvalidDose, "doseGrams must be finite")
        }
    }

    val parameters: GrindParameters get() = GrindParameters(grind, motor, feed)

    fun normalizedDose(): GrindStep = copy(doseGrams = ReferenceDose.normalizeOrNull(doseGrams))

    companion object {
        const val DEFAULT_GRIND = 830
        const val DEFAULT_MOTOR = 1200
        const val DEFAULT_FEED = 88
        const val DEFAULT_DOSE_GRAMS = 18.0

        val DEFAULT = GrindStep(
            grind = DEFAULT_GRIND,
            motor = DEFAULT_MOTOR,
            feed = DEFAULT_FEED,
            doseGrams = DEFAULT_DOSE_GRAMS,
        )

        fun fromParameters(parameters: GrindParameters, doseGrams: Double? = null): GrindStep =
            GrindStep(parameters.grind, parameters.motor, parameters.feed, doseGrams)
    }
}

/**
 * Immutable ordered plan of 1..5 steps. The device only ever holds one step at a time;
 * the app synchronizes steps one by one. Steps cannot be reordered, only added (copying
 * the current last step including its dose) or removed (keeping at least one step).
 */
@Serializable
data class GrindStepPlan(val steps: List<GrindStep>) {
    init {
        if (steps.size !in MIN_STEPS..MAX_STEPS) {
            throw DomainValidationException(
                DomainError.InvalidStepCount,
                "step count must be in $MIN_STEPS..$MAX_STEPS, was ${steps.size}",
            )
        }
    }

    val firstStep: GrindStep get() = steps.first()
    val parameters: GrindParameters get() = firstStep.parameters
    val canAppendStep: Boolean get() = steps.size < MAX_STEPS

    /** Copies the last step's parameters and doseGrams; no-op when already at 5 steps. */
    fun appendStep(): GrindStepPlan {
        if (!canAppendStep) return this
        return GrindStepPlan(steps + steps.last())
    }

    /** Removes the step at [index]; no-op when only one step remains or index is invalid. */
    fun removeStep(index: Int): GrindStepPlan {
        if (steps.size <= MIN_STEPS || index !in steps.indices) return this
        return GrindStepPlan(steps.filterIndexed { i, _ -> i != index })
    }

    fun updateStep(index: Int, step: GrindStep): GrindStepPlan {
        require(index in steps.indices) { "step index $index out of bounds" }
        return GrindStepPlan(steps.toMutableList().apply { this[index] = step })
    }

    fun normalizedDoses(): GrindStepPlan =
        GrindStepPlan(steps.map { it.normalizedDose() })

    companion object {
        const val MIN_STEPS = 1
        const val MAX_STEPS = 5

        fun of(first: GrindStep = GrindStep.DEFAULT): GrindStepPlan = GrindStepPlan(listOf(first))

        @Throws(DomainValidationException::class)
        fun of(steps: List<GrindStep>): GrindStepPlan = GrindStepPlan(steps.toList())
    }
}

/**
 * A complete grind recipe belonging to a drink, optionally targeting a grinder and
 * linked to zero or more beans.
 *
 * @param id Local entity identity ([UUID]).
 * @param beanIds Order-preserving, deduplicated bean links for the whole profile.
 * @param steps Ordered 1..5 steps; the first step mirrors single-step summary fields.
 * @param createdAt Creation timestamp in UTC epoch milliseconds.
 */
data class GrindProfile(
    val id: UUID = UUID.randomUUID(),
    val name: String,
    val drinkId: UUID? = null,
    val beanIds: List<UUID> = emptyList(),
    val grinderId: UUID? = null,
    val steps: List<GrindStep> = listOf(GrindStep.DEFAULT),
    val createdAt: Long = System.currentTimeMillis(),
) {
    init {
        require(name.isNotBlank()) { "Profile name must not be blank" }
        require(steps.size in GrindStepPlan.MIN_STEPS..GrindStepPlan.MAX_STEPS) {
            "Profile must have 1..5 steps"
        }
    }

    val stepPlan: GrindStepPlan get() = GrindStepPlan.of(steps)
    val firstStep: GrindStep get() = steps.first()
    val grind: Int get() = firstStep.grind
    val motor: Int get() = firstStep.motor
    val feed: Int get() = firstStep.feed
    val doseGrams: Double? get() = firstStep.doseGrams

    fun withStepPlan(plan: GrindStepPlan): GrindProfile = copy(steps = plan.steps)
}

/** Order-preserving, duplicate-free many-to-many bean/profile link helpers. */
object BeanLinks {
    fun dedupe(ids: List<UUID>): List<UUID> =
        if (ids.size <= 1) ids else ids.distinct()

    fun link(ids: List<UUID>, beanId: UUID): List<UUID> =
        if (beanId in ids) ids else ids + beanId

    fun unlink(ids: List<UUID>, beanId: UUID): List<UUID> =
        if (beanId in ids) ids.filterNot { it == beanId } else ids
}

/**
 * Separates the saved profile plan from the current editing draft (ADR 0004).
 *
 * - Only an explicit [save] (or repository save) persists changes.
 * - [stepsToPush] always captures the current editing draft (normalized), even when unsaved,
 *   and never mutates [savedStepPlan] or implies any UI "dirty" indicator.
 */
class GrindProfileEditState(
    savedStepPlan: GrindStepPlan,
    savedGrinderId: UUID? = null,
) {
    constructor(profile: GrindProfile) : this(profile.stepPlan, profile.grinderId)
    constructor(savedParameters: GrindParameters, savedDoseGrams: Double?) : this(
        GrindStepPlan.of(GrindStep.fromParameters(savedParameters, savedDoseGrams)),
    )

    var savedStepPlan: GrindStepPlan = savedStepPlan
        private set
    var savedGrinderId: UUID? = savedGrinderId
        private set
    var editingStepPlan: GrindStepPlan = savedStepPlan
    var editingGrinderId: UUID? = savedGrinderId

    val isDirty: Boolean
        get() = editingStepPlan != savedStepPlan || editingGrinderId != savedGrinderId

    val parametersToPush: GrindParameters get() = editingStepPlan.parameters
    val stepsToPush: GrindStepPlan get() = editingStepPlan.normalizedDoses()

    fun updateStep(index: Int, step: GrindStep) {
        editingStepPlan = editingStepPlan.updateStep(index, step)
    }

    fun appendStep() {
        editingStepPlan = editingStepPlan.appendStep()
    }

    fun removeStep(index: Int) {
        editingStepPlan = editingStepPlan.removeStep(index)
    }

    /** Commits the normalized editing plan to [savedStepPlan] and returns it for persistence. */
    fun save(): GrindStepPlan {
        val normalized = editingStepPlan.normalizedDoses()
        editingStepPlan = normalized
        savedStepPlan = normalized
        savedGrinderId = editingGrinderId
        return normalized
    }

    fun discardChanges() {
        editingStepPlan = savedStepPlan
        editingGrinderId = savedGrinderId
    }

    /** Follows an external association update unless this draft already changed the target. */
    fun updateSavedGrinderId(grinderId: UUID?) {
        if (editingGrinderId == savedGrinderId) editingGrinderId = grinderId
        savedGrinderId = grinderId
    }
}

/** Captured output of the new-profile wizard. */
data class NewProfileDraft(
    val name: String,
    val beanIds: List<UUID>,
    val grinderId: UUID?,
    val stepPlan: GrindStepPlan,
) {
    val firstStep: GrindStep get() = stepPlan.firstStep
}

/** Pure state machine for the multi-step new-profile wizard. */
class NewProfileFlowState(
    val beans: List<Bean>,
    val grinders: List<Grinder>,
) {
    enum class Step { Name, Beans, Parameters }

    var name: String = ""
    var selectedBeanIds: List<UUID> = emptyList()
        private set
    var selectedGrinderId: UUID? = grinders.firstOrNull { it.isDefault }?.id
    var showsFinishedBeans: Boolean = false
    var stepPlan: GrindStepPlan = GrindStepPlan.of(GrindStep.DEFAULT)

    private var stepIndex = 0

    val steps: List<Step>
        get() = buildList {
            add(Step.Name)
            if (beans.isNotEmpty()) add(Step.Beans)
            add(Step.Parameters)
        }

    val currentStep: Step get() = steps[stepIndex.coerceIn(0, steps.lastIndex)]

    val canAdvance: Boolean
        get() = when (currentStep) {
            Step.Name -> name.trim().isNotEmpty()
            Step.Beans, Step.Parameters -> true
        }

    val availableBeans: List<Bean>
        get() = beans.filter { bean ->
            showsFinishedBeans || !bean.isFinished || bean.id in selectedBeanIds
        }

    val draft: NewProfileDraft
        get() = NewProfileDraft(
            name = name.trim(),
            beanIds = BeanLinks.dedupe(selectedBeanIds),
            grinderId = selectedGrinderId,
            stepPlan = stepPlan.normalizedDoses(),
        )

    fun toggleBean(bean: Bean) {
        selectedBeanIds = if (bean.id in selectedBeanIds) {
            selectedBeanIds.filterNot { it == bean.id }
        } else {
            selectedBeanIds + bean.id
        }
    }

    fun advance() {
        if (canAdvance) stepIndex = (stepIndex + 1).coerceAtMost(steps.lastIndex)
    }

    fun goBack() {
        stepIndex = (stepIndex - 1).coerceAtLeast(0)
    }
}
