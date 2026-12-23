package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrindProfileDomainTest {

    @Test
    fun `defaults are grind 830 motor 1200 feed 88 dose 18`() {
        assertEquals(GrindStep(830, 1200, 88, 18.0), GrindStep.DEFAULT)
        val profile = GrindProfile(name = "标准")
        assertEquals(830, profile.grind)
        assertEquals(1200, profile.motor)
        assertEquals(88, profile.feed)
        assertEquals(18.0, profile.doseGrams)
        assertEquals(1, profile.steps.size)
    }

    @Test
    fun `device ranges are enforced inclusively`() {
        GrindStep(0, 0, 0)
        GrindStep(1500, 1500, 150)

        assertThrowsDomain(DomainError.InvalidGrind) { GrindStep(-1, 1200, 88) }
        assertThrowsDomain(DomainError.InvalidGrind) { GrindStep(1501, 1200, 88) }
        assertThrowsDomain(DomainError.InvalidMotor) { GrindStep(830, -1, 88) }
        assertThrowsDomain(DomainError.InvalidMotor) { GrindStep(830, 1501, 88) }
        assertThrowsDomain(DomainError.InvalidFeed) { GrindStep(830, 1200, -1) }
        assertThrowsDomain(DomainError.InvalidFeed) { GrindStep(830, 1200, 151) }
    }

    @Test
    fun `nullable dose normalizes to 1-100 only when non-null`() {
        assertNull(ReferenceDose.normalizeOrNull(null))
        assertEquals(1.0, ReferenceDose.normalize(0.5), 1e-9)
        assertEquals(1.0, ReferenceDose.normalize(1.0), 1e-9)
        assertEquals(18.5, ReferenceDose.normalize(18.5), 1e-9)
        assertEquals(100.0, ReferenceDose.normalize(101.0), 1e-9)

        val plan = GrindStepPlan.of(
            listOf(
                GrindStep(20, 1100, 60, 101.0),
                GrindStep(50, 1200, 70, 0.5),
                GrindStep(80, 1300, 80, null),
            ),
        ).normalizedDoses()
        assertEquals(listOf(100.0, 1.0, null), plan.steps.map { it.doseGrams })
    }

    @Test
    fun `appendStep copies last step including dose and caps at five`() {
        var plan = GrindStepPlan.of(GrindStep(20, 1100, 60, 18.0))
        plan = plan.appendStep()
        assertEquals(2, plan.steps.size)
        assertEquals(GrindStep(20, 1100, 60, 18.0), plan.steps[1])

        plan = plan.updateStep(1, GrindStep(50, 1200, 70, null)).appendStep()
        assertEquals(GrindStep(50, 1200, 70, null), plan.steps[2])

        repeat(3) { plan = plan.appendStep() }
        assertEquals(5, plan.steps.size)
        assertFalse(plan.canAppendStep)
        assertEquals(5, plan.appendStep().steps.size)
    }

    @Test
    fun `removeStep keeps minimum one step and reindexes remaining`() {
        val first = GrindStep(20, 1100, 60, 18.0)
        val second = GrindStep(50, 1200, 70, 20.0)
        val third = GrindStep(80, 1300, 80, null)
        var plan = GrindStepPlan.of(listOf(first, second, third))

        plan = plan.removeStep(1)
        assertEquals(listOf(first, third), plan.steps)
        assertEquals(0, plan.steps.indexOf(first))
        assertEquals(1, plan.steps.indexOf(third))

        assertEquals(listOf(first), plan.removeStep(1).removeStep(0).steps)
        val single = GrindStepPlan.of(first)
        assertEquals(listOf(first), single.removeStep(0).steps)
    }

    @Test
    fun `plan rejects empty or more than five steps and exposes no reorder API`() {
        assertThrowsDomain(DomainError.InvalidStepCount) { GrindStepPlan.of(emptyList()) }
        assertThrowsDomain(DomainError.InvalidStepCount) {
            GrindStepPlan.of(List(6) { GrindStep.DEFAULT })
        }
        val methodNames = GrindStepPlan::class.java.declaredMethods.map { it.name.lowercase() }
        assertFalse(
            methodNames.any {
                it.contains("reorder") || it.contains("swap") || (it.contains("move") && !it.contains("remove"))
            },
        )
    }

    @Test
    fun `edit state keeps save and push strictly separate`() {
        val state = GrindProfileEditState(GrindParameters(830, 1200, 88), 18.0)
        assertFalse(state.isDirty)

        state.updateStep(0, GrindStep(950, 1200, 88, 101.0))
        state.appendStep()
        assertTrue(state.isDirty)

        val toPush = state.stepsToPush
        assertEquals(950, toPush.steps[0].grind)
        assertEquals(100.0, toPush.steps[0].doseGrams)
        assertEquals(2, toPush.steps.size)

        // Pushing must not mutate saved or editing draft.
        assertEquals(830, state.savedStepPlan.steps[0].grind)
        assertEquals(101.0, state.editingStepPlan.steps[0].doseGrams)
        assertTrue(state.isDirty)

        val saved = state.save()
        assertFalse(state.isDirty)
        assertEquals(2, saved.steps.size)
        assertEquals(100.0, state.savedStepPlan.steps[0].doseGrams)
        assertEquals(100.0, state.savedStepPlan.steps[1].doseGrams)

        state.updateStep(0, GrindStep(500, 900, 50, null))
        state.discardChanges()
        assertFalse(state.isDirty)
        assertEquals(950, state.editingStepPlan.steps[0].grind)
    }

    @Test
    fun `grinder association participates in dirty save discard and external updates`() {
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        val third = UUID.randomUUID()
        val state = GrindProfileEditState(GrindStepPlan.of(), savedGrinderId = first)

        state.editingGrinderId = second
        assertTrue(state.isDirty)
        state.discardChanges()
        assertEquals(first, state.editingGrinderId)
        assertFalse(state.isDirty)

        state.editingGrinderId = second
        state.save()
        assertEquals(second, state.savedGrinderId)
        assertFalse(state.isDirty)

        state.updateSavedGrinderId(third)
        assertEquals(third, state.editingGrinderId)
        state.editingGrinderId = null
        state.updateSavedGrinderId(first)
        assertNull(state.editingGrinderId)
        assertEquals(first, state.savedGrinderId)
        assertTrue(state.isDirty)
    }
    @Test
    fun `bean links dedupe preserving insertion order`() {
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        var ids = emptyList<UUID>()
        ids = BeanLinks.link(ids, a)
        ids = BeanLinks.link(ids, b)
        ids = BeanLinks.link(ids, a)
        assertEquals(listOf(a, b), ids)
        assertEquals(listOf(b), BeanLinks.unlink(ids, a))
        assertEquals(listOf(a, b), BeanLinks.dedupe(listOf(a, b, a, b)))
    }

    @Test
    fun `wizard captures only the default grinder and never adds a selection step`() {
        val finished = Bean(name = "喝完", color = "#4a6fa5", isFinished = true)
        val active = Bean(name = "使用中", color = "#4a6fa5")
        val g1 = Grinder(transportAddress = "AA:01", name = "吧台磨", isDefault = true)
        val g2 = Grinder(transportAddress = "AA:02", name = "手冲磨")

        val empty = NewProfileFlowState(emptyList(), emptyList())
        assertEquals(listOf(NewProfileFlowState.Step.Name, NewProfileFlowState.Step.Parameters), empty.steps)
        assertNull(empty.selectedGrinderId)
        empty.name = "   "
        empty.advance()
        assertEquals(NewProfileFlowState.Step.Name, empty.currentStep)

        val flow = NewProfileFlowState(listOf(finished, active), listOf(g2, g1))
        assertEquals(
            listOf(NewProfileFlowState.Step.Name, NewProfileFlowState.Step.Beans, NewProfileFlowState.Step.Parameters),
            flow.steps,
        )
        assertEquals(g1.id, flow.selectedGrinderId)
        assertEquals(listOf(active.id), flow.availableBeans.map { it.id })

        flow.toggleBean(finished)
        flow.toggleBean(active)
        assertEquals(listOf(finished.id, active.id), flow.selectedBeanIds)
        flow.toggleBean(finished)
        assertEquals(listOf(active.id), flow.selectedBeanIds)
        flow.toggleBean(finished)
        assertEquals(listOf(active.id, finished.id), flow.selectedBeanIds)
        assertEquals(listOf(finished.id, active.id), flow.availableBeans.map { it.id })

        flow.name = "  早间配方  "
        flow.advance()
        flow.advance()
        assertEquals(NewProfileFlowState.Step.Parameters, flow.currentStep)
        flow.stepPlan = flow.stepPlan.appendStep()
        flow.goBack()
        assertEquals(NewProfileFlowState.Step.Beans, flow.currentStep)

        assertEquals("早间配方", flow.draft.name)
        assertEquals(g1.id, flow.draft.grinderId)
        assertEquals(2, flow.draft.stepPlan.steps.size)
    }

    private fun assertThrowsDomain(expected: DomainError, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected DomainValidationException($expected)")
        } catch (e: DomainValidationException) {
            assertEquals(expected, e.error)
        }
    }
}
