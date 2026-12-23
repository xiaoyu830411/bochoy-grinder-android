package com.yanglinkui.bochoy.grinder.ui.safety

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SafetyUseScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun safetyScreen_showsExactContentStructureAndAcknowledges() {
        var acknowledged = false
        composeRule.setContent {
            BochoyGrinderTheme {
                SafetyUseScreen(onAcknowledge = { acknowledged = true })
            }
        }

        composeRule.onNodeWithTag("screen.safety").assertIsDisplayed()
        composeRule.onNodeWithTag("safety.content").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.safety_compatibility))
            .assertIsDisplayed()
        listOf(
            R.string.safety_monitor_title,
            R.string.safety_bluetooth_title,
            R.string.safety_stop_title,
            R.string.safety_manual_title,
        ).forEach { res ->
            composeRule.onNodeWithText(context.getString(res)).assertIsDisplayed()
        }

        composeRule.onNodeWithTag("safety.acknowledge").performClick()
        assertTrue(acknowledged)
    }

    @Test
    fun safetySheet_reviewsSameContentWithoutAcknowledgeButton() {
        var dismissed = false
        composeRule.setContent {
            BochoyGrinderTheme {
                SafetyUseSheet(onDismiss = { dismissed = true })
            }
        }

        composeRule.onNodeWithTag("safety.content").assertIsDisplayed()
        composeRule.onNodeWithTag("safety.acknowledge").assertDoesNotExist()
        composeRule.onNodeWithTag("safety.done").performClick()
        assertTrue(dismissed)
    }
}
