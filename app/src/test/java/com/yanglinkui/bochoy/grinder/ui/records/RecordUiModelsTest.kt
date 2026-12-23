package com.yanglinkui.bochoy.grinder.ui.records

import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.RecordListFilter
import com.yanglinkui.bochoy.grinder.domain.RecordOrigin
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordUiModelsTest {

    private fun record(
        origin: RecordOrigin = RecordOrigin.appSession,
        startedAt: Long = 1_000L,
        endedAt: Long = 31_000L,
        pending: Boolean = true,
        rating: Int? = null,
        notes: String? = null,
    ): GrindRecord = GrindRecord(
        origin = origin,
        startedAt = startedAt,
        endedAt = endedAt,
        rating = rating,
        notes = notes,
        pending = pending,
    ).recomputePending()

    @Test
    fun `filter counts and visible records split all versus pending`() {
        val pending = record()
        val done = record(rating = 4)
        val records = listOf(done, pending)
        val counts = recordFilterCounts(records)
        assertEquals(2, counts.all)
        assertEquals(1, counts.pending)
        assertEquals(records, visibleRecordsForFilter(records, RecordListFilter.all))
        assertEquals(listOf(pending), visibleRecordsForFilter(records, RecordListFilter.pending))
    }

    @Test
    fun `card presentation prioritizes incomplete and pending badges then current`() {
        val configId = java.util.UUID.randomUUID()
        val base = record().copy(
            configId = configId,
            configName = "Standard",
            drinkName = "Latte",
            beanNames = listOf("Gesha", "Kenya"),
            manuallyStopped = true,
            grind = 830,
            motor = 1200,
            feed = 88,
        )
        val pendingCard = presentRecordCard(base, isCurrent = true, manuallyStoppedLabel = "Manually stopped")
        assertEquals("Latte", pendingCard.drinkTitle)
        assertEquals("Standard · Gesha · Kenya · Manually stopped", pendingCard.subtitle)
        assertEquals("830", pendingCard.primaryGrind)
        assertEquals("· 1200 · 88", pendingCard.secondaryParams)
        assertEquals(listOf(RecordBadge.Pending), pendingCard.badges)
        assertNull(pendingCard.ratingStars)

        val annotated = base.copy(rating = 4).recomputePending()
        val currentCard = presentRecordCard(annotated, isCurrent = true, manuallyStoppedLabel = "Manually stopped")
        assertEquals(listOf(RecordBadge.Current), currentCard.badges)
        assertEquals(listOf(true, true, true, true, false), currentCard.ratingStars)

        val incomplete = annotated.copy(runStatus = RunStatus.incomplete, plannedStepCount = 3)
        val incompleteCard = presentRecordCard(incomplete, isCurrent = false, manuallyStoppedLabel = "Manually stopped")
        assertEquals(listOf(RecordBadge.Incomplete), incompleteCard.badges)
        assertEquals(3, incompleteCard.plannedStepCount)
    }

    @Test
    fun `detail presentation never shows pending badge and computes current per profile`() {
        val configId = java.util.UUID.randomUUID()
        val older = record(startedAt = 1_000L).copy(configId = configId, pending = true)
        val newer = record(startedAt = 2_000L).copy(configId = configId, pending = true)
        val all = listOf(older, newer)

        val olderDetail = presentRecordDetail(older, all)
        assertFalse(RecordBadge.Pending in olderDetail.badges)
        assertFalse(RecordBadge.Current in olderDetail.badges)

        val newerDetail = presentRecordDetail(newer, all)
        assertEquals(listOf(RecordBadge.Current), newerDetail.badges)
        assertFalse(RecordBadge.Pending in newerDetail.badges)
    }

    @Test
    fun `card and detail survive deleted source entities via snapshots`() {
        // Simulate a record whose source drink/profile/beans/grinder were deleted:
        // snapshots remain populated and no live entities are required for presentation.
        val snapshot = record(rating = 5).copy(
            configId = null,
            configName = "Deleted Profile",
            drinkName = "Deleted Drink",
            beanNames = listOf("Deleted Bean"),
            grinderName = "Deleted Grinder",
            grind = 700,
            motor = 1000,
            feed = 50,
        )
        val card = presentRecordCard(snapshot, isCurrent = false, manuallyStoppedLabel = "Manual")
        assertEquals("Deleted Drink", card.drinkTitle)
        assertEquals("Deleted Profile · Deleted Bean", card.subtitle)
        assertEquals(listOf(true, true, true, true, true), card.ratingStars)

        val detail = presentRecordDetail(snapshot, listOf(snapshot))
        assertEquals("Deleted Drink", detail.drinkTitle)
        assertEquals("Deleted Bean", detail.beanNamesLine)
        assertEquals("Deleted Profile · Deleted Grinder", detail.configAndGrinderLine)
        assertTrue(detail.showSingleStepParams)
    }

    @Test
    fun `optional number parser treats blank as null and rejects invalid or out of range`() {
        assertEquals(OptionalNumber.Blank, parseOptionalNumber("   "))
        assertEquals(OptionalNumber.Valid(18.5), parseOptionalNumber(" 18.5 "))
        assertEquals(OptionalNumber.Valid(18.5), parseOptionalNumber("18,5"))
        assertEquals(OptionalNumber.Invalid, parseOptionalNumber("abc"))
        assertEquals(OptionalNumber.Invalid, parseOptionalNumber("-1"))
        assertEquals(OptionalNumber.Invalid, parseOptionalNumber("NaN"))
        assertEquals(OptionalNumber.Invalid, parseOptionalNumber("Infinity"))
        assertEquals(OptionalNumber.Invalid, parseOptionalNumber("101", max = 100.0))

        assertEquals("", formatOptionalNumber(null))
        assertEquals("18", formatOptionalNumber(18.0))
        assertEquals("17.5", formatOptionalNumber(17.5))
    }

    @Test
    fun `quick capture draft validates and never clears pending by itself`() {
        val pending = record()
        val draft = QuickCaptureDraft.from(pending).copy(
            beanWeight = "18",
            groundWeight = "17.5",
            temperature = "24",
            humidity = "50",
        )
        val values = draft.valuesOrNull()!!
        assertEquals(18.0, values.beanWeight!!, 1e-9)
        val saved = pending.copy(
            beanWeight = values.beanWeight,
            groundWeight = values.groundWeight,
            temperature = values.temperature,
            humidity = values.humidity,
        ).recomputePending()
        assertTrue(saved.pending)

        assertFalse(QuickCaptureDraft(beanWeight = "-5").isValid)
        assertFalse(QuickCaptureDraft(humidity = "120").isValid)
        assertNull(QuickCaptureDraft(beanWeight = "abc").valuesOrNull())
    }

    @Test
    fun `quick capture countdown resets on interaction and fires once at ten seconds`() {
        val timer = QuickCaptureCountdown(totalSeconds = 10)
        assertEquals(10, timer.remainingSeconds)
        repeat(6) { assertFalse(timer.tick()) }
        assertEquals(4, timer.remainingSeconds)

        timer.onInteraction()
        assertEquals(10, timer.remainingSeconds)
        repeat(9) { assertFalse(timer.tick()) }
        assertEquals(1, timer.remainingSeconds)
        assertTrue(timer.tick())
        assertTrue(timer.isExpired)
        assertEquals(0, timer.remainingSeconds)
        assertFalse(timer.tick())
    }

    @Test
    fun `record edit draft clears pending only for annotations`() {
        val pending = record()
        val fieldOnly = RecordEditDraft.from(pending).copy(
            fieldData = QuickCaptureDraft(beanWeight = "18", groundWeight = "18", temperature = "25", humidity = "50"),
        )
        assertTrue(fieldOnly.applyTo(pending)!!.pending)

        val whitespaceNote = fieldOnly.copy(notes = " ")
        assertFalse(whitespaceNote.applyTo(pending)!!.pending)

        val rated = fieldOnly.copy(rating = 3)
        assertFalse(rated.applyTo(pending)!!.pending)

        val liquidOnly = fieldOnly.copy(liquidWeight = "36")
        assertFalse(liquidOnly.applyTo(pending)!!.pending)

        val brewOnly = fieldOnly.copy(brewTime = "28")
        assertFalse(brewOnly.applyTo(pending)!!.pending)

        val clearedNote = RecordEditDraft.from(rated.applyTo(pending)!!).copy(rating = null, notes = "")
        assertTrue(clearedNote.applyTo(pending)!!.pending)
    }

    @Test
    fun `reconcile draft restricts to single-step profiles when recording enabled`() {
        val drink = Drink(name = "Latte")
        val otherDrink = Drink(name = "Americano")
        val single = GrindProfile(
            name = "Single",
            drinkId = drink.id,
            steps = listOf(GrindStep(grind = 900, motor = 1100, feed = 70, doseGrams = 18.0)),
        )
        val multi = GrindProfile(
            name = "Multi",
            drinkId = drink.id,
            steps = listOf(GrindStep.DEFAULT, GrindStep.DEFAULT),
        )

        val visible = reconcileProfilesForDrink(listOf(single, multi), drink.id)
        assertEquals(listOf(single, multi), visible)
        assertTrue(hasMultiStepProfile(visible))
        assertTrue(reconcileProfilesForDrink(listOf(single), null).isEmpty())

        var draft = ReconcileDraft(startedAt = 1_000L)
        assertEquals(60L, draft.durationSeconds)
        assertFalse(draft.canSave(recordingEnabled = true))

        // Multi-step cannot be selected even when recording is enabled.
        draft = draft.selectDrink(drink.id).selectProfile(multi, recordingEnabled = true)
        assertNull(draft.selectedProfile)
        assertFalse(draft.canSave(recordingEnabled = true))

        // Single-step pre-fills actual parameters from the profile snapshot.
        draft = draft.selectProfile(single, recordingEnabled = true)
        assertEquals("900", draft.grindText)
        assertEquals("1100", draft.motorText)
        assertEquals("70", draft.feedText)
        assertTrue(draft.canSave(recordingEnabled = true))
        assertFalse(draft.canSave(recordingEnabled = false))

        // Changing drink resets selected profile.
        draft = draft.selectDrink(otherDrink.id)
        assertNull(draft.selectedProfile)
        assertFalse(draft.canSave(recordingEnabled = true))
    }

    @Test
    fun `reconcile parameters clamp to device ranges and validate typed input and duration`() {
        val drink = Drink(name = "Latte")
        val single = GrindProfile(name = "Single", drinkId = drink.id)
        var draft = ReconcileDraft(startedAt = 10_000L, endedAt = 25_500L)
            .selectDrink(drink.id)
            .selectProfile(single, recordingEnabled = true)

        assertEquals(15L, draft.durationSeconds)
        assertTrue(draft.isTimestampValid)

        // Step feed up to upper bound 150 and grind down to 0.
        repeat(200) { draft = draft.stepFeed(1) }
        assertEquals("150", draft.feedText)
        assertEquals(150, draft.stepFeed(1).parsedFeed)

        repeat(2000) { draft = draft.stepGrind(-1) }
        assertEquals("0", draft.grindText)

        // Typing invalid or out-of-range values blocks saving.
        assertNull(draft.copy(grindText = "1501").parametersOrNull)
        assertNull(draft.copy(motorText = "-1").parametersOrNull)
        assertNull(draft.copy(feedText = "151").parametersOrNull)
        assertNull(draft.copy(grindText = "").parametersOrNull)
        assertFalse(draft.copy(grindText = "abc").canSave(recordingEnabled = true))

        // End before start is invalid.
        val inverted = draft.copy(startedAt = 30_000L, endedAt = 20_000L)
        assertFalse(inverted.isTimestampValid)
        assertEquals(0L, inverted.durationSeconds)
        assertFalse(inverted.canSave(recordingEnabled = true))

        // Multi-step snapshot steps produce per-step duration and dose text.
        val step = RunStepSnapshot(GrindStep.DEFAULT, 1_000L, 22_000L, SessionOrigin.appInitiated, false)
        assertEquals(21, elapsedSeconds(step.startedAt, step.endedAt))
        assertEquals("18 g", formatDoseGrams(18.0))
        assertEquals("—", formatDoseGrams(null))
    }

    @Test
    fun `timestamp formatting matches locale patterns without year in list header`() {
        val zone = ZoneId.of("UTC")
        val epoch = Instant.parse("2026-12-12T14:30:05Z").toEpochMilli()

        val en = RecordTimeFormat.monthDayTime(epoch, zone, Locale.US)
        assertTrue(en, en.startsWith("Dec 12"))
        assertFalse(en.contains("2026"))

        val zh = RecordTimeFormat.monthDayTime(epoch, zone, Locale.SIMPLIFIED_CHINESE)
        assertTrue(zh, zh.startsWith("12月12日"))
        assertFalse(zh.contains("2026"))

        val hms = RecordTimeFormat.hourMinuteSecond(epoch, zone, Locale.US)
        assertTrue(hms, hms.contains("30:05"))
        assertTrue(RecordTimeFormat.fullDateTime(epoch, zone, Locale.US).contains("2026"))
    }
}
