package com.yanglinkui.bochoy.grinder.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.yanglinkui.bochoy.grinder.ui.model.SlideStartGesture
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import kotlin.math.roundToInt

@Composable
fun SlideActionControl(
    title: String,
    accessibilityLabel: String,
    icon: ImageVector,
    tint: Color,
    progressTint: Color,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabledTitle: String? = null,
    identifier: String = "slideAction",
) {
    var offset by remember { mutableFloatStateOf(0f) }
    val displayedOffset by animateFloatAsState(
        targetValue = offset,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
        label = "slideOffset",
    )
    val haptics = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }

    fun perform() {
        if (!enabled) return
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onTrigger()
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().height(64.dp).testTag("$identifier.track"),
    ) {
        val trackWidth = maxWidth
        val thumbWidth = trackWidth / 3
        val density = LocalDensity.current
        val maxOffset = with(density) {
            (trackWidth.toPx() - thumbWidth.toPx() - 8.dp.toPx()).coerceAtLeast(0f)
        }
        val progressWidth = thumbWidth + 8.dp + with(density) { displayedOffset.toDp() }

        Box(
            Modifier.fillMaxSize().background(BochoyColors.SliderTrack, RoundedCornerShape(19.dp)),
        )
        Box(
            Modifier.width(progressWidth).height(64.dp)
                .background(progressTint, RoundedCornerShape(19.dp)),
        )
        Text(
            text = if (enabled) title else disabledTitle ?: title,
            modifier = Modifier.align(Alignment.Center)
                .padding(start = thumbWidth + 14.dp, end = 15.dp),
            color = BochoyColors.Muted,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
        )

        val thumbModifier = Modifier
            .offset { IntOffset(displayedOffset.roundToInt() + with(density) { 4.dp.roundToPx() }, 0) }
            .padding(vertical = 4.dp)
            .width(thumbWidth)
            .height(56.dp)
            .background(
                if (enabled) tint else BochoyColors.SliderDisabled,
                RoundedCornerShape(15.dp),
            )
            .testTag("$identifier.handle")
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (enabled && event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar)
                ) {
                    perform()
                    true
                } else {
                    false
                }
            }
            .semantics {
                contentDescription = accessibilityLabel
                role = Role.Button
                if (enabled) {
                    onClick {
                        perform()
                        true
                    }
                }
            }
            .pointerInput(enabled, maxOffset) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val result = SlideStartGesture(offset).release(offset, maxOffset, true)
                        offset = result.gesture.offset
                        if (result.triggered) perform()
                    },
                    onDragCancel = { offset = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        offset = (offset + dragAmount).coerceIn(0f, maxOffset)
                    },
                )
            }

        Box(thumbModifier, contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = BochoyColors.Background)
        }
    }
}
