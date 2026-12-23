package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordFactoryTest {

    private val sentStep = GrindStep(grind = 920, motor = 1150, feed = 80, doseGrams = 19.0)
    private val beanA = UUID.randomUUID()
    private val beanB = UUID.randomUUID()
    private val context = RecordFactory.ConfigContext(
        configId = UUID.randomUUID(),
        configName = "拿铁标准",
        drinkName = "拿铁",
        beanIds = listOf(beanA, beanB),
        beanNames = listOf("耶加雪菲", "瑰夏"),
        grinderName = "CRYSTAL-E57C",
        referenceDoseGrams = 18.0,
    )

    private fun appSummary(manuallyStopped: Boolean = false) = SessionSummary(
        origin = SessionOrigin.appInitiated,
        manuallyStopped = manuallyStopped,
        startedAt = 1_000_000L,
        endedAt = 1_030_000L,
    )

    @Test
    fun `auto record snapshots actual sent step and leaves deferred fields blank`() {
        val record = RecordFactory.makeAutoRecord(appSummary(), sentStep, context)!!
        assertEquals(RecordOrigin.appSession, record.origin)
        assertEquals(920, record.grind)
        assertEquals(1150, record.motor)
        assertEquals(80, record.feed)
        assertEquals("拿铁标准", record.configName)
        assertEquals("拿铁", record.drinkName)
        assertEquals(listOf(beanA, beanB), record.beanIds)
        assertEquals(listOf("耶加雪菲", "瑰夏"), record.beanNames)
        assertEquals("CRYSTAL-E57C", record.grinderName)
        assertEquals(1_000_000L, record.startedAt)
        assertEquals(1_030_000L, record.endedAt)
        assertEquals(1, record.plannedStepCount)
        assertEquals(RunStatus.complete, record.runStatus)
        assertTrue(record.pending)

        assertNull(record.beanWeight)
        assertNull(record.groundWeight)
        assertNull(record.temperature)
        assertNull(record.humidity)
        assertNull(record.liquidWeight)
        assertNull(record.brewTime)
        assertNull(record.rating)
        assertNull(record.notes)
    }

    @Test
    fun `manual stop flag is preserved on auto record`() {
        assertTrue(RecordFactory.makeAutoRecord(appSummary(true), sentStep, context)!!.manuallyStopped)
    }

    @Test
    fun `physical-only sessions never auto-record`() {
        val physical = appSummary().copy(origin = SessionOrigin.physicalButton)
        assertNull(RecordFactory.makeAutoRecord(physical, sentStep, context))
    }

    @Test
    fun `disabled recording at start prevents auto record`() {
        assertNull(RecordFactory.makeAutoRecord(appSummary(), sentStep, context, recordingEnabledAtStart = false))
    }

    @Test
    fun `multi-step aggregate stores actual snapshots status and planned count`() {
        val snapshots = listOf(
            RunStepSnapshot(
                step = GrindStep(20, 1100, 60, 18.0),
                startedAt = 1_000L,
                endedAt = 1_020L,
                origin = SessionOrigin.appInitiated,
                manuallyStopped = false,
            ),
            RunStepSnapshot(
                step = GrindStep(50, 1200, 70, null),
                startedAt = 1_100L,
                endedAt = 1_120L,
                origin = SessionOrigin.appInitiated,
                manuallyStopped = true,
            ),
        )
        val record = RecordFactory.makeMultiStepRecord(
            snapshots = snapshots,
            plannedStepCount = 3,
            status = RunStatus.incomplete,
            context = context,
        )!!
        assertEquals(RecordOrigin.appSession, record.origin)
        assertEquals(1_000L, record.startedAt)
        assertEquals(1_120L, record.endedAt)
        assertEquals(3, record.plannedStepCount)
        assertEquals(2, record.executedStepCount)
        assertEquals(RunStatus.incomplete, record.runStatus)
        assertEquals(snapshots, record.stepSnapshots)
        assertEquals(20, record.grind)
        assertEquals(1100, record.motor)
        assertEquals(60, record.feed)
        assertTrue(record.manuallyStopped)
        assertNull(record.beanWeight)
        assertTrue(record.pending)
    }

    @Test
    fun `multi-step record rejects empty snapshots physical steps and disabled recording`() {
        val appSnap = RunStepSnapshot(GrindStep.DEFAULT, 1_000L, 1_010L, SessionOrigin.appInitiated, false)
        val physSnap = RunStepSnapshot(GrindStep.DEFAULT, 2_000L, 2_010L, SessionOrigin.physicalButton, false)

        assertNull(RecordFactory.makeMultiStepRecord(emptyList(), 2, RunStatus.incomplete, context))
        assertNull(
            RecordFactory.makeMultiStepRecord(
                listOf(appSnap, physSnap), 2, RunStatus.complete, context,
            ),
        )
        assertNull(
            RecordFactory.makeMultiStepRecord(
                listOf(appSnap), 2, RunStatus.incomplete, context,
                recordingEnabledAtFirstAppStart = false,
            ),
        )
    }

    @Test
    fun `manual record rejects multi-step and always has null grinderName`() {
        val edited = GrindParameters(777, 999, 66)
        val manual = RecordFactory.makeManualRecord(
            context = context,
            parameters = edited,
            startedAt = 5_000L,
            endedAt = 5_030L,
            plannedStepCount = 1,
        )!!
        assertEquals(RecordOrigin.manualReconciliation, manual.origin)
        assertEquals(777, manual.grind)
        assertEquals(999, manual.motor)
        assertEquals(66, manual.feed)
        assertNull("Manual reconciliation never snapshots a grinder name", manual.grinderName)
        assertFalse(manual.manuallyStopped)
        assertTrue(manual.pending)

        assertNull(
            RecordFactory.makeManualRecord(context, edited, 5_000L, 5_030L, plannedStepCount = 2),
        )
        assertNull(
            RecordFactory.makeManualRecord(
                context, edited, 5_000L, 5_030L, plannedStepCount = 1, recordingEnabled = false,
            ),
        )

        val multiProfile = GrindProfile(
            name = "两段",
            steps = listOf(GrindStep.DEFAULT, GrindStep.DEFAULT),
        )
        assertFalse(RecordFactory.canReconcileManually(multiProfile, recordingEnabled = true))
        assertTrue(RecordFactory.canReconcileManually(multiProfile.copy(steps = listOf(GrindStep.DEFAULT)), true))
    }

    @Test
    fun `pending clears only for rating liquidWeight brewTime or nonempty notes`() {
        val base = RecordFactory.makeAutoRecord(appSummary(), sentStep, context)!!

        assertFalse(base.copy(rating = 4).recomputePending().pending)
        assertFalse(base.copy(liquidWeight = 36.0).recomputePending().pending)
        assertFalse(base.copy(brewTime = 28.0).recomputePending().pending)
        assertFalse(base.copy(notes = "略苦").recomputePending().pending)

        val fieldDataOnly = base.copy(
            beanWeight = 18.0,
            groundWeight = 17.8,
            temperature = 24.0,
            humidity = 52.0,
        ).recomputePending()
        assertTrue(fieldDataOnly.pending)

        assertTrue(base.copy(notes = "").recomputePending().pending)
        val cleared = base.copy(rating = 5).recomputePending()
        assertFalse(cleared.pending)
        assertTrue(cleared.copy(rating = null).recomputePending().pending)
    }

    @Test
    fun `current effective record is latest startedAt per configId`() {
        val config1 = UUID.randomUUID()
        val config2 = UUID.randomUUID()
        val old = record(config1, startedAt = 100L)
        val latest = record(config1, startedAt = 200L).copy(pending = true)
        val other = record(config2, startedAt = 150L)
        val noConfig = record(null, startedAt = 999L)

        val current = RecordCurrency.currentIds(listOf(old, latest, other, noConfig))
        assertEquals(setOf(latest.id, other.id), current)
    }

    @Test
    fun `record list filter and five star display`() {
        val pending = record(UUID.randomUUID(), 100L)
        val done = record(UUID.randomUUID(), 200L).copy(rating = 3).recomputePending()
        assertEquals(listOf(pending.id), RecordListFilter.pending.apply(listOf(pending, done)).map { it.id })
        assertEquals(listOf(true, true, true, false, false), RecordRatingStars.stars(3))
        assertEquals(List(5) { true }, RecordRatingStars.stars(5))
    }

    @Test
    fun `kotlinx serialization preserves steps doses and run snapshots`() {
        val json = Json { encodeDefaults = true; explicitNulls = true }
        val steps = listOf(
            GrindStep(20, 1100, 60, 18.0),
            GrindStep(50, 1200, 70, null),
        )
        val decodedSteps = json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(GrindStep.serializer()),
            json.encodeToString(kotlinx.serialization.builtins.ListSerializer(GrindStep.serializer()), steps),
        )
        assertEquals(steps, decodedSteps)
        assertNull(decodedSteps[1].doseGrams)

        val snapshots = listOf(
            RunStepSnapshot(steps[0], 1_000L, 1_020L, SessionOrigin.appInitiated, false),
            RunStepSnapshot(steps[1], 1_100L, 1_120L, SessionOrigin.physicalButton, true),
        )
        val encoded = json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(RunStepSnapshot.serializer()),
            snapshots,
        )
        val decoded = json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(RunStepSnapshot.serializer()),
            encoded,
        )
        assertEquals(snapshots, decoded)
    }

    private fun record(configId: UUID?, startedAt: Long) = GrindRecord(
        origin = RecordOrigin.appSession,
        startedAt = startedAt,
        endedAt = startedAt + 10_000L,
        configId = configId,
        configName = "标准",
        drinkName = "拿铁",
        grind = 830,
        motor = 1200,
        feed = 88,
    )
}
