package com.yanglinkui.bochoy.grinder

import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.yanglinkui.bochoy.grinder.ui.components.SlideActionControl
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyColors
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SlideActionControlTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tapDoesNotTriggerButAccessibilityActionDoes() {
        var triggers = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                SlideActionControl(
                    title = "Start Grinding",
                    accessibilityLabel = "Start Grinding",
                    icon = Icons.Outlined.PlayArrow,
                    tint = BochoyColors.Accent,
                    progressTint = BochoyColors.BlueSoft,
                    onTrigger = { triggers++ },
                    modifier = Modifier.width(300.dp).testTag("slide"),
                    identifier = "slide",
                )
            }
        }

        composeRule.onNodeWithTag("slide.handle").performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(0, triggers) }

        composeRule.onNodeWithTag("slide.handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.runOnIdle { assertEquals(1, triggers) }
    }

    @Test
    fun completedSwipeTriggers() {
        var triggers = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                SlideActionControl(
                    title = "Start Grinding",
                    accessibilityLabel = "Start Grinding",
                    icon = Icons.Outlined.PlayArrow,
                    tint = BochoyColors.Accent,
                    progressTint = BochoyColors.BlueSoft,
                    onTrigger = { triggers++ },
                    modifier = Modifier.width(300.dp),
                    identifier = "slide",
                )
            }
        }

        composeRule.onNodeWithTag("slide.handle").completeSlide()
        composeRule.runOnIdle { assertEquals(1, triggers) }
    }
}
