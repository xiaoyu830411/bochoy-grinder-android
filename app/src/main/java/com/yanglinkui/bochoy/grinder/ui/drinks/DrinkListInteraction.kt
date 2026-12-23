package com.yanglinkui.bochoy.grinder.ui.drinks

import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.DrinkRules
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Pure Kotlin port of the frozen iOS drink-row gesture arbitration and long-press reorder state.
 * All distances are in pixels (the caller converts dp with LocalDensity).
 */

enum class DrinkRowGestureMode {
    Idle,
    Pending,
    Swiping,
    Dragging,
    Scrolling,
}

sealed interface DrinkRowMovement {
    data object None : DrinkRowMovement
    data object CancelDrag : DrinkRowMovement
    data class Drag(val translationY: Float) : DrinkRowMovement
}

sealed interface DrinkRowRelease {
    data object None : DrinkRowRelease
    data object Tap : DrinkRowRelease
    data object CommitDrag : DrinkRowRelease
    data class SetActionsOpen(val open: Boolean) : DrinkRowRelease
}

class DrinkRowInteractionState(
    val actionWidth: Float = 144f,
    val settleThreshold: Float = 56f,
) {
    var mode: DrinkRowGestureMode = DrinkRowGestureMode.Idle
        private set
    var revealedWidth: Float = 0f
        private set
    private var initialReveal: Float = 0f

    fun begin(isOpen: Boolean) {
        mode = DrinkRowGestureMode.Pending
        initialReveal = if (isOpen) actionWidth else 0f
        revealedWidth = initialReveal
    }

    fun longPress(): Boolean {
        if (mode != DrinkRowGestureMode.Pending) return false
        mode = DrinkRowGestureMode.Dragging
        return true
    }

    fun update(
        width: Float,
        height: Float,
        hasReordered: Boolean = false,
    ): DrinkRowMovement {
        val isHorizontal = abs(width) > 12f && abs(width) > abs(height)
        when (mode) {
            DrinkRowGestureMode.Pending -> {
                if (isHorizontal) {
                    mode = DrinkRowGestureMode.Swiping
                    updateReveal(width)
                } else if (abs(height) > 10f) {
                    mode = DrinkRowGestureMode.Scrolling
                }
            }
            DrinkRowGestureMode.Swiping -> updateReveal(width)
            DrinkRowGestureMode.Dragging -> {
                if (!hasReordered && abs(width) > 44f && abs(height) < 1f) {
                    mode = DrinkRowGestureMode.Swiping
                    updateReveal(width)
                    return DrinkRowMovement.CancelDrag
                }
                return DrinkRowMovement.Drag(height)
            }
            DrinkRowGestureMode.Idle, DrinkRowGestureMode.Scrolling -> Unit
        }
        return DrinkRowMovement.None
    }

    fun end(width: Float, height: Float): DrinkRowRelease {
        if (mode == DrinkRowGestureMode.Swiping) updateReveal(width)
        val release = when (mode) {
            DrinkRowGestureMode.Pending -> DrinkRowRelease.Tap
            DrinkRowGestureMode.Dragging -> DrinkRowRelease.CommitDrag
            DrinkRowGestureMode.Swiping -> DrinkRowRelease.SetActionsOpen(revealedWidth > settleThreshold)
            DrinkRowGestureMode.Idle, DrinkRowGestureMode.Scrolling -> DrinkRowRelease.None
        }
        mode = DrinkRowGestureMode.Idle
        return release
    }

    private fun updateReveal(translationX: Float) {
        revealedWidth = (initialReveal - translationX).coerceIn(0f, actionWidth)
    }
}

/**
 * Temporary visual order during a direct long-press drag; persistence happens once on [endDrag].
 * [rowHeight] defaults to the prototype's 86 pt row height in pixels.
 */
class DrinkListReorderState(
    var rowHeight: Float = 86f,
) {
    var draggingId: UUID? = null
        private set
    var orderedIds: List<UUID> = emptyList()
        private set
    var draggedOffset: Float = 0f
        private set
    private var startIndex: Int = 0
    private var currentIndex: Int = 0

    val isReordering: Boolean get() = draggingId != null

    fun beginDrag(id: UUID, ids: List<UUID>): Boolean {
        val index = ids.indexOf(id)
        if (index < 0) return false
        draggingId = id
        orderedIds = ids.toList()
        startIndex = index
        currentIndex = index
        draggedOffset = 0f
        return true
    }

    fun updateDrag(translationY: Float) {
        val id = draggingId ?: return
        if (orderedIds.isEmpty() || rowHeight <= 0f) return
        val rowDelta = rowDeltaForTranslation(translationY, rowHeight)
        val target = (startIndex + rowDelta).coerceIn(0, orderedIds.lastIndex)
        if (target != currentIndex) {
            val mutable = orderedIds.toMutableList()
            val moved = mutable.removeAt(currentIndex)
            mutable.add(target, moved)
            orderedIds = mutable
            currentIndex = target
        }
        draggedOffset = translationY - (currentIndex - startIndex) * rowHeight
        if (id !in orderedIds) endDrag()
    }

    fun endDrag(): List<UUID> {
        val result = orderedIds
        reset()
        return result
    }

    fun cancelDrag() {
        reset()
    }

    fun sorted(drinks: List<Drink>): List<Drink> {
        if (!isReordering) return drinks
        val byId = drinks.associateBy { it.id }
        return orderedIds.mapNotNull { byId[it] }
    }

    private fun reset() {
        draggingId = null
        orderedIds = emptyList()
        draggedOffset = 0f
        startIndex = 0
        currentIndex = 0
    }

    companion object {
        /** Matches Swift's `.rounded()` (half away from zero) for positive and negative drags. */
        fun rowDeltaForTranslation(translationY: Float, rowHeight: Float): Int {
            if (rowHeight <= 0f || !translationY.isFinite()) return 0
            val rows = translationY / rowHeight
            return if (rows >= 0f) floor(rows + 0.5f).toInt() else ceil(rows - 0.5f).toInt()
        }

        /** Accessible keyboard / TalkBack reorder by [delta] positions (-1 = up, +1 = down). */
        fun movedIds(currentIds: List<UUID>, id: UUID, delta: Int): List<UUID> {
            val from = currentIds.indexOf(id)
            if (from < 0 || delta == 0) return currentIds
            return DrinkRules.reorderedIds(currentIds, from, from + delta)
        }
    }
}
