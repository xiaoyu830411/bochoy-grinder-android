package com.yanglinkui.bochoy.grinder

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe

/** Drags from the thumb across the track, beyond the control's deliberate release threshold. */
internal fun SemanticsNodeInteraction.completeSlide() {
    performTouchInput {
        swipe(
            start = Offset(width * 0.25f, height / 2f),
            end = Offset(width * 2.5f, height / 2f),
            durationMillis = 300,
        )
    }
}
