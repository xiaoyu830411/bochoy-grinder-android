package com.yanglinkui.bochoy.grinder.ui.profiles

import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan

/**
 * Compact Bundle-safe encoding for [GrindStepPlan] so unsaved profile/wizard drafts survive
 * `SaveableStateHolder` tab switches and process recreation without AndroidX dependencies.
 * Format: `grind,motor,feed,dose;...` with an empty dose field for `null`.
 */
internal fun encodeGrindStepPlan(plan: GrindStepPlan): String =
    plan.steps.joinToString(";") { step ->
        listOf(
            step.grind.toString(),
            step.motor.toString(),
            step.feed.toString(),
            step.doseGrams?.toString().orEmpty(),
        ).joinToString(",")
    }

internal fun decodeGrindStepPlan(encoded: String): GrindStepPlan? = runCatching {
    if (encoded.isBlank()) return null
    val steps = encoded.split(";").map { part ->
        val fields = part.split(",")
        require(fields.size == 4) { "Malformed step: $part" }
        GrindStep(
            grind = fields[0].toInt(),
            motor = fields[1].toInt(),
            feed = fields[2].toInt(),
            doseGrams = fields[3].takeIf { it.isNotBlank() }?.toDouble(),
        )
    }
    require(steps.size in GrindStepPlan.MIN_STEPS..GrindStepPlan.MAX_STEPS)
    GrindStepPlan.of(steps)
}.getOrNull()
