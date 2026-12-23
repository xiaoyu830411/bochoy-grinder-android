package com.yanglinkui.bochoy.grinder.ui.profiles

import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.NewProfileFlowState
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileDraftCodecsTest {

    @Test
    fun stepPlanCodecRoundTripsMultiStepWithNullableDoses() {
        val plan = GrindStepPlan.of(
            listOf(
                GrindStep(950, 1250, 92, 17.5),
                GrindStep(880, 1200, 88, null),
                GrindStep(830, 1200, 88, 18.0),
                GrindStep(800, 1150, 84, null),
            ),
        )
        assertEquals(plan, decodeGrindStepPlan(encodeGrindStepPlan(plan)))
    }

    @Test
    fun stepPlanCodecRejectsMalformedOrOutOfBoundsInput() {
        assertNull(decodeGrindStepPlan(""))
        assertNull(decodeGrindStepPlan("830,1200,88"))
        assertNull(decodeGrindStepPlan("830,1200,88,NaN"))
        assertNull(decodeGrindStepPlan("830,1200,88,Infinity"))
        assertNull(decodeGrindStepPlan("9999,1200,88,18"))
        val sixSteps = List(6) { "830,1200,88,18" }.joinToString(";")
        assertNull(decodeGrindStepPlan(sixSteps))
    }

    @Test
    fun restoredDirtyEditorSurvivesSyncFromProfileWithoutLosingDraft() {
        val profile = GrindProfile(
            id = UUID.randomUUID(),
            name = "Americano",
            steps = listOf(GrindStep.DEFAULT),
        )
        val dirtyDraft = GrindStepPlan.of(GrindStep.DEFAULT.copy(grind = 950))
        val editor = ObservableProfileEditor.restored(profile.id, profile.stepPlan, dirtyDraft)

        assertTrue(editor.isDirty)
        assertEquals(950, editor.editingPlan.firstStep.grind)

        // Simulates LaunchedEffect(profile) firing after SaveableStateHolder restoration.
        editor.syncFromProfile(profile)

        assertTrue(editor.isDirty)
        assertEquals(950, editor.editingPlan.firstStep.grind)
        assertEquals(830, editor.savedPlan.firstStep.grind)
        assertEquals(950, editor.captureForSend().firstStep.grind)
    }

    @Test
    fun restoredCleanEditorAdoptsExternalProfileUpdatesOnSync() {
        val profile = GrindProfile(
            id = UUID.randomUUID(),
            name = "Americano",
            steps = listOf(GrindStep.DEFAULT),
        )
        val editor = ObservableProfileEditor.restored(profile.id, profile.stepPlan, profile.stepPlan)
        assertFalse(editor.isDirty)

        val updated = profile.copy(steps = listOf(GrindStep.DEFAULT.copy(grind = 910, doseGrams = null)))
        editor.syncFromProfile(updated)

        assertFalse(editor.isDirty)
        assertEquals(910, editor.editingPlan.firstStep.grind)
        assertNull(editor.editingPlan.firstStep.doseGrams)
    }

    @Test
    fun restoredEditorPreservesExplicitlyClearedGrinderDraft() {
        val grinderId = UUID.randomUUID()
        val profile = GrindProfile(
            id = UUID.randomUUID(),
            name = "Filter",
            grinderId = grinderId,
            steps = listOf(GrindStep.DEFAULT),
        )
        val editor = ObservableProfileEditor.restored(
            profileId = profile.id,
            savedPlan = profile.stepPlan,
            editingPlan = profile.stepPlan,
            savedGrinderId = grinderId,
            editingGrinderId = null,
        )

        assertTrue(editor.isDirty)
        assertEquals(grinderId, editor.savedGrinderId)
        assertNull(editor.editingGrinderId)
        editor.syncFromProfile(profile)
        assertNull(editor.editingGrinderId)

        editor.commitSave()
        assertNull(editor.savedGrinderId)
        assertFalse(editor.isDirty)
    }

    @Test
    fun restoredWizardKeepsDraftAndSyncsCatalogWithoutReset() {
        val bean = Bean(id = UUID.randomUUID(), name = "Ethiopia", color = "#4a6fa5")
        val grinder = Grinder(id = UUID.randomUUID(), name = "CRYSTAL", transportAddress = "02:00:00:00:00:01")
        val plan = GrindStepPlan.of(listOf(GrindStep.DEFAULT, GrindStep.DEFAULT.copy(grind = 900, doseGrams = null)))

        val wizard = NewProfileWizardUiState.restored(
            name = "Two Step",
            beanIds = listOf(bean.id),
            grinderId = grinder.id,
            showsFinishedBeans = true,
            stepPlan = plan,
            stepIndex = 3,
        )
        wizard.syncCatalog(listOf(bean))

        assertEquals("Two Step", wizard.name)
        assertEquals(listOf(bean.id), wizard.selectedBeanIds)
        assertEquals(grinder.id, wizard.selectedGrinderId)
        assertTrue(wizard.showsFinishedBeans)
        assertEquals(plan, wizard.stepPlan)
        assertEquals(NewProfileFlowState.Step.Parameters, wizard.currentStep)
        assertEquals(listOf(bean), wizard.availableBeans)
        wizard.syncCatalog(emptyList())
        assertEquals(grinder.id, wizard.selectedGrinderId)
    }
}
