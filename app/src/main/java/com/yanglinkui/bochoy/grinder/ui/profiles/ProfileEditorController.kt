package com.yanglinkui.bochoy.grinder.ui.profiles

import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindProfileEditState
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import java.util.UUID

/**
 * UI-boundary controller separating the persisted [savedStepPlan] from the [editingStepPlan].
 *
 * - Ordinary entry edits parameters and explicit [commitSave] persists; [captureForSend] pushes
 *   the current draft without saving (ADR 0004).
 * - Structural entry adds/removes steps in the draft only, persisted by [commitSave].
 * - Room re-emits the profile when beans are linked/unlinked; [syncFromProfile] preserves an
 *   unsaved step draft while still adopting external step changes when the draft is clean.
 */
class ProfileEditorController(
    initialProfile: GrindProfile,
) {
    var profileId: UUID = initialProfile.id
        private set
    var editState: GrindProfileEditState = GrindProfileEditState(initialProfile)
        private set

    val savedStepPlan: GrindStepPlan get() = editState.savedStepPlan
    val savedGrinderId: UUID? get() = editState.savedGrinderId
    val editingStepPlan: GrindStepPlan get() = editState.editingStepPlan
    val editingGrinderId: UUID? get() = editState.editingGrinderId
    val isDirty: Boolean get() = editState.isDirty
    val canAppendStep: Boolean get() = editingStepPlan.canAppendStep

    fun updateStep(index: Int, step: GrindStep) {
        editState.updateStep(index, step)
    }

    fun appendStep(): Boolean {
        if (!editState.editingStepPlan.canAppendStep) return false
        editState.appendStep()
        return true
    }

    fun removeStep(index: Int): Boolean {
        val plan = editState.editingStepPlan
        if (plan.steps.size <= GrindStepPlan.MIN_STEPS || index !in plan.steps.indices) return false
        editState.removeStep(index)
        return true
    }

    fun updateGrinder(grinderId: UUID?) {
        editState.editingGrinderId = grinderId
    }

    /** Captures the normalized current draft for preparation without saving it. */
    fun captureForSend(): GrindStepPlan = editState.stepsToPush

    /** Explicit Save: normalizes doses into both saved and editing plans. */
    fun commitSave(): GrindStepPlan = editState.save()

    fun discardChanges() {
        editState.discardChanges()
    }

    fun syncFromProfile(profile: GrindProfile) {
        if (profile.id != profileId) {
            profileId = profile.id
            editState = GrindProfileEditState(profile)
            return
        }
        val incoming = profile.stepPlan
        if (!editState.isDirty &&
            (incoming != editState.savedStepPlan || profile.grinderId != editState.savedGrinderId)
        ) {
            editState = GrindProfileEditState(profile)
        } else if (profile.grinderId != editState.savedGrinderId) {
            editState.updateSavedGrinderId(profile.grinderId)
        }
    }
}
