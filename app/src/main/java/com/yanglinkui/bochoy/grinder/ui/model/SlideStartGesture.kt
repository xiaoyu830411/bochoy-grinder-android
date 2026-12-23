package com.yanglinkui.bochoy.grinder.ui.model

/** Pure gesture rule shared by start and stop sliders. Ordinary taps never trigger an action. */
data class SlideStartGesture(val offset: Float = 0f) {
    fun update(translation: Float, maxOffset: Float): SlideStartGesture {
        val maximum = maxOffset.coerceAtLeast(0f)
        return copy(offset = translation.coerceIn(0f, maximum))
    }

    fun release(
        finalTranslation: Float,
        maxOffset: Float,
        isEnabled: Boolean,
    ): SlideReleaseResult {
        val updated = update(finalTranslation, maxOffset)
        val triggered = isEnabled && updated.offset >= maxOffset.coerceAtLeast(0f) * TRIGGER_FRACTION
        return SlideReleaseResult(
            gesture = if (triggered) updated else SlideStartGesture(),
            triggered = triggered,
        )
    }

    companion object {
        const val TRIGGER_FRACTION = 0.72f
    }
}

data class SlideReleaseResult(
    val gesture: SlideStartGesture,
    val triggered: Boolean,
)
