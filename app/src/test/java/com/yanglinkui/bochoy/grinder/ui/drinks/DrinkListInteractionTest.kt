package com.yanglinkui.bochoy.grinder.ui.drinks

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrinkListInteractionTest {

    @Test
    fun tapWhenPendingReleasesAsTap() {
        val state = DrinkRowInteractionState(actionWidth = 144f, settleThreshold = 56f)
        state.begin(isOpen = false)
        assertEquals(DrinkRowGestureMode.Pending, state.mode)
        assertEquals(DrinkRowRelease.Tap, state.end(width = 2f, height = 3f))
        assertEquals(DrinkRowGestureMode.Idle, state.mode)
    }

    @Test
    fun horizontalSwipeRevealsAndSettlesActionsOpenPastThreshold() {
        val state = DrinkRowInteractionState(actionWidth = 144f, settleThreshold = 56f)
        state.begin(isOpen = false)
        val movement = state.update(width = -70f, height = -4f)
        assertEquals(DrinkRowMovement.None, movement)
        assertEquals(DrinkRowGestureMode.Swiping, state.mode)
        assertEquals(70f, state.revealedWidth, 0.001f)
        assertEquals(DrinkRowRelease.SetActionsOpen(true), state.end(width = -70f, height = -4f))
    }

    @Test
    fun smallHorizontalSwipeSettlesActionsClosed() {
        val state = DrinkRowInteractionState(actionWidth = 144f, settleThreshold = 56f)
        state.begin(isOpen = true)
        state.update(width = 20f, height = 0f)
        assertEquals(124f, state.revealedWidth, 0.001f)
        assertEquals(DrinkRowRelease.SetActionsOpen(true), state.end(width = 20f, height = 0f))
        state.begin(isOpen = true)
        state.update(width = 100f, height = 0f)
        assertEquals(DrinkRowRelease.SetActionsOpen(false), state.end(width = 100f, height = 0f))
    }

    @Test
    fun verticalMovementBeforeLongPressYieldsToScrollWithoutReordering() {
        val state = DrinkRowInteractionState()
        state.begin(isOpen = false)
        state.update(width = 2f, height = 14f)
        assertEquals(DrinkRowGestureMode.Scrolling, state.mode)
        assertEquals(DrinkRowRelease.None, state.end(width = 2f, height = 14f))
        assertFalse(state.longPress())
    }

    @Test
    fun longPressActivatesDragAndReportsVerticalTranslation() {
        val state = DrinkRowInteractionState()
        state.begin(isOpen = true)
        assertTrue(state.longPress())
        assertEquals(DrinkRowGestureMode.Dragging, state.mode)
        assertEquals(DrinkRowMovement.Drag(42f), state.update(width = 0f, height = 42f))
        assertEquals(DrinkRowRelease.CommitDrag, state.end(width = 0f, height = 42f))
    }

    @Test
    fun unreorderedHorizontalFlickDuringLongPressCancelsDragIntoSwipe() {
        val state = DrinkRowInteractionState()
        state.begin(isOpen = false)
        assertTrue(state.longPress())
        val movement = state.update(width = -60f, height = 0f, hasReordered = false)
        assertEquals(DrinkRowMovement.CancelDrag, movement)
        assertEquals(DrinkRowGestureMode.Swiping, state.mode)
        assertEquals(DrinkRowRelease.SetActionsOpen(true), state.end(width = -60f, height = 0f))
    }

    @Test
    fun reorderedDragDoesNotCancelIntoSwipe() {
        val state = DrinkRowInteractionState()
        state.begin(isOpen = false)
        assertTrue(state.longPress())
        val movement = state.update(width = -80f, height = 100f, hasReordered = true)
        assertEquals(DrinkRowMovement.Drag(100f), movement)
        assertEquals(DrinkRowGestureMode.Dragging, state.mode)
    }

    @Test
    fun reorderMovesItemAndResetsOffsetAfterCrossingRowBoundary() {
        val ids = List(4) { UUID.randomUUID() }
        val reorder = DrinkListReorderState(rowHeight = 86f)
        assertTrue(reorder.beginDrag(ids[1], ids))
        assertEquals(ids[1], reorder.draggingId)

        reorder.updateDrag(90f)
        assertEquals(listOf(ids[0], ids[2], ids[1], ids[3]), reorder.orderedIds)
        assertEquals(4f, reorder.draggedOffset, 0.001f)

        reorder.updateDrag(-180f)
        assertEquals(listOf(ids[1], ids[0], ids[2], ids[3]), reorder.orderedIds)
        assertEquals(-94f, reorder.draggedOffset, 0.001f)

        val committed = reorder.endDrag()
        assertEquals(listOf(ids[1], ids[0], ids[2], ids[3]), committed)
        assertFalse(reorder.isReordering)
        assertNull(reorder.draggingId)
        assertEquals(0f, reorder.draggedOffset, 0f)
    }

    @Test
    fun reorderClampsToListEndsAndCancelRestoresOriginalOrder() {
        val drinks = listOf("A", "B", "C").map { name ->
            com.yanglinkui.bochoy.grinder.domain.Drink(name = name)
        }
        val ids = drinks.map { it.id }
        val reorder = DrinkListReorderState(rowHeight = 86f)
        reorder.beginDrag(ids.first(), ids)
        reorder.updateDrag(9999f)
        assertEquals(listOf(ids[1], ids[2], ids[0]), reorder.orderedIds)
        assertEquals(listOf(drinks[1], drinks[2], drinks[0]), reorder.sorted(drinks))

        reorder.cancelDrag()
        assertEquals(drinks, reorder.sorted(drinks))
        assertFalse(reorder.isReordering)
    }

    @Test
    fun rowDeltaUsesHalfAwayFromZeroLikeSwift() {
        assertEquals(0, DrinkListReorderState.rowDeltaForTranslation(42f, 86f))
        assertEquals(1, DrinkListReorderState.rowDeltaForTranslation(43f, 86f))
        assertEquals(0, DrinkListReorderState.rowDeltaForTranslation(-42f, 86f))
        assertEquals(-1, DrinkListReorderState.rowDeltaForTranslation(-43f, 86f))
        assertEquals(0, DrinkListReorderState.rowDeltaForTranslation(Float.NaN, 86f))
    }

    @Test
    fun accessibleMoveUpDownProducesExpectedOrder() {
        val ids = List(3) { UUID.randomUUID() }
        assertEquals(listOf(ids[1], ids[0], ids[2]), DrinkListReorderState.movedIds(ids, ids[1], -1))
        assertEquals(listOf(ids[0], ids[2], ids[1]), DrinkListReorderState.movedIds(ids, ids[1], 1))
        assertEquals(ids, DrinkListReorderState.movedIds(ids, ids[0], -1))
        assertEquals(ids, DrinkListReorderState.movedIds(ids, ids[2], 1))
    }
}
