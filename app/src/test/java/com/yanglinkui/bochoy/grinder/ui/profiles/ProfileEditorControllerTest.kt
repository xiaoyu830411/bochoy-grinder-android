package com.yanglinkui.bochoy.grinder.ui.profiles

import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileEditorControllerTest {

    private val baseProfile = GrindProfile(
        name = "Latte",
        steps = listOf(GrindStep(830, 1200, 88, 18.0)),
    )

    @Test
    fun captureForSendReturnsNormalizedDraftWithoutMutatingSavedPlan() {
        val controller = ProfileEditorController(baseProfile)
        controller.updateStep(0, GrindStep(900, 1300, 90, 0.2))
        controller.appendStep()

        val toPush = controller.captureForSend()
        assertEquals(2, toPush.steps.size)
        assertEquals(900, toPush.steps[0].grind)
        assertEquals(1.0, toPush.steps[0].doseGrams!!, 0.0001)
        // Appending copies the current last step (including its edited 0.2 -> normalized 1.0 g dose).
        assertEquals(1.0, toPush.steps[1].doseGrams!!, 0.0001)

        // Unsaved: saved plan remains the original single-step 830/1200/88/18.
        assertTrue(controller.isDirty)
        assertEquals(1, controller.savedStepPlan.steps.size)
        assertEquals(830, controller.savedStepPlan.firstStep.grind)
    }

    @Test
    fun commitSaveNormalizesDosesAndClearsDirtyFlag() {
        val controller = ProfileEditorController(baseProfile)
        controller.updateStep(0, GrindStep(1000, 1200, 88, 120.0))
        val saved = controller.commitSave()

        assertEquals(100.0, saved.firstStep.doseGrams!!, 0.0001)
        assertFalse(controller.isDirty)
        assertEquals(saved, controller.savedStepPlan)
        assertEquals(saved, controller.editingStepPlan)
    }

    @Test
    fun structuralStepAddCopiesLastStepAndRemoveKeepsAtLeastOne() {
        val controller = ProfileEditorController(baseProfile)
        repeat(6) { controller.appendStep() }
        assertEquals(5, controller.editingStepPlan.steps.size)
        assertFalse(controller.canAppendStep)

        repeat(6) { controller.removeStep(0) }
        assertEquals(1, controller.editingStepPlan.steps.size)
        assertFalse(controller.removeStep(0))
    }

    @Test
    fun syncFromProfilePreservesDirtyDraftButAdoptsExternalChangesWhenClean() {
        val controller = ProfileEditorController(baseProfile)
        controller.updateStep(0, GrindStep(950, 1200, 88, null))

        // Room emits bean-link update with unchanged steps: dirty draft must survive.
        val beanLinked = baseProfile.copy(beanIds = listOf(java.util.UUID.randomUUID()))
        controller.syncFromProfile(beanLinked)
        assertEquals(950, controller.editingStepPlan.firstStep.grind)
        assertEquals(null, controller.editingStepPlan.firstStep.doseGrams)
        assertTrue(controller.isDirty)

        // Discard -> clean -> external step update is adopted.
        controller.discardChanges()
        val external = baseProfile.withStepPlan(
            com.yanglinkui.bochoy.grinder.domain.GrindStepPlan.of(
                GrindStep.fromParameters(GrindParameters(700, 1100, 80), 20.0),
            ),
        )
        controller.syncFromProfile(external)
        assertEquals(700, controller.editingStepPlan.firstStep.grind)
        assertFalse(controller.isDirty)
    }

    @Test
    fun switchingProfileIdReinitializesDraft() {
        val controller = ProfileEditorController(baseProfile)
        controller.updateStep(0, GrindStep(1200, 1200, 88, 18.0))
        val other = GrindProfile(name = "Pour Over", steps = listOf(GrindStep(600, 900, 50, null)))
        controller.syncFromProfile(other)
        assertEquals(other.id, controller.profileId)
        assertEquals(600, controller.editingStepPlan.firstStep.grind)
        assertFalse(controller.isDirty)
    }
}
