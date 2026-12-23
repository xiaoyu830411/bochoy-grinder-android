package com.yanglinkui.bochoy.grinder.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideStartGestureTest {
    @Test
    fun ordinaryTapDoesNotTrigger() {
        val result = SlideStartGesture().release(0f, 200f, true)
        assertFalse(result.triggered)
        assertEquals(0f, result.gesture.offset)
    }

    @Test
    fun translationBelowThresholdSpringsBack() {
        val result = SlideStartGesture().release(143.99f, 200f, true)
        assertFalse(result.triggered)
        assertEquals(0f, result.gesture.offset)
    }

    @Test
    fun translationAtSeventyTwoPercentTriggers() {
        val result = SlideStartGesture().release(144f, 200f, true)
        assertTrue(result.triggered)
        assertEquals(144f, result.gesture.offset)
    }

    @Test
    fun disabledGestureDoesNotTriggerEvenAtEnd() {
        val result = SlideStartGesture().release(200f, 200f, false)
        assertFalse(result.triggered)
        assertEquals(0f, result.gesture.offset)
    }

    @Test
    fun translationIsClampedToAvailableTravel() {
        val result = SlideStartGesture().release(250f, 200f, true)
        assertTrue(result.triggered)
        assertEquals(200f, result.gesture.offset)
    }

    @Test
    fun backwardsTranslationIsClampedToStart() {
        val updated = SlideStartGesture().update(-50f, 200f)
        assertEquals(0f, updated.offset)
    }
}
