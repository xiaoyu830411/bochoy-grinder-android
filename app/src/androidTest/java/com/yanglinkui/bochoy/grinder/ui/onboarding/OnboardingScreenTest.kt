package com.yanglinkui.bochoy.grinder.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val devices = listOf(
        DiscoveredGrinder("02:00:00:00:0A:12", "CRYSTAL-A12", -42),
        DiscoveredGrinder("02:00:00:00:0B:07", "CRYSTAL-B07", -68),
    )

    @Test
    fun onboarding_scansSettlesSelectsAndCapsNameAtTwentyCodePoints() {
        var startCount = 0
        var stopCount = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                OnboardingScreen(
                    discoveredGrinders = devices,
                    onStartScan = { startCount += 1 },
                    onStopScan = { stopCount += 1 },
                    onPair = { _, _ -> Result.success(Unit) },
                    onSkip = {},
                    onCompleted = {},
                )
            }
        }

        assertEquals(1, startCount)
        composeRule.onNodeWithTag("onboarding.pair").assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.onboarding_scanning))
            .assertIsDisplayed()

        awaitScanSettled()
        composeRule.onNodeWithText(
            context.getString(R.string.onboarding_found, devices.size),
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("onboarding.device.CRYSTAL-A12").performClick()
        composeRule.waitForIdle()
        val defaultName = context.getString(R.string.onboarding_default_name)
        composeRule.onNodeWithTag("onboarding.name").assertTextEquals(defaultName)

        composeRule.onNodeWithTag("onboarding.name").performTextClearance()
        composeRule.onNodeWithTag("onboarding.name").performTextInput("磨".repeat(21))
        composeRule.onNodeWithTag("onboarding.name").assertTextEquals("磨".repeat(20))
        composeRule.onNodeWithTag("onboarding.pair").assertIsEnabled()

        composeRule.onNodeWithTag("onboarding.rescan").performClick()
        composeRule.waitForIdle()
        assertEquals(2, startCount)
        assertTrue(stopCount >= 1)
        composeRule.onNodeWithTag("onboarding.name").assertDoesNotExist()
    }

    @Test
    fun onboarding_failedPairShowsErrorAndRetryCompletesWithTrimmedName() {
        var attempts = 0
        var completed = false
        var received: Pair<DiscoveredGrinder, String>? = null
        composeRule.setContent {
            BochoyGrinderTheme {
                OnboardingScreen(
                    discoveredGrinders = devices,
                    onStartScan = {},
                    onStopScan = {},
                    onPair = { device, name ->
                        attempts += 1
                        received = device to name
                        if (attempts == 1) Result.failure(IllegalStateException("boom"))
                        else Result.success(Unit)
                    },
                    onSkip = {},
                    onCompleted = { completed = true },
                    scanSettleMillis = 50L,
                )
            }
        }
        awaitScanSettled()

        composeRule.onNodeWithTag("onboarding.device.CRYSTAL-A12").performClick()
        composeRule.onNodeWithTag("onboarding.name").performTextClearance()
        composeRule.onNodeWithTag("onboarding.name").performTextInput("  吧台磨  ")
        composeRule.onNodeWithTag("onboarding.pair").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding.error").assertIsDisplayed()
        assertFalse(completed)
        assertEquals(1, attempts)

        composeRule.onNodeWithTag("onboarding.pair").performClick()
        composeRule.waitForIdle()

        assertTrue(completed)
        assertEquals(2, attempts)
        assertEquals(devices.first(), received?.first)
        assertEquals("吧台磨", received?.second)
    }

    @Test
    fun onboarding_blankNameDisablesPairAndSkipNotifiesParent() {
        var skipped = false
        composeRule.setContent {
            BochoyGrinderTheme {
                OnboardingScreen(
                    discoveredGrinders = devices,
                    onStartScan = {},
                    onStopScan = {},
                    onPair = { _, _ -> Result.success(Unit) },
                    onSkip = { skipped = true },
                    onCompleted = {},
                    scanSettleMillis = 10L,
                )
            }
        }
        awaitScanSettled()

        composeRule.onNodeWithTag("onboarding.device.CRYSTAL-B07").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding.name").performTextClearance()
        composeRule.onNodeWithTag("onboarding.name").performTextInput("   ")
        composeRule.onNodeWithTag("onboarding.pair").assertIsNotEnabled()

        composeRule.onNodeWithTag("onboarding.skip").performClick()
        assertTrue(skipped)
    }

    private fun awaitScanSettled() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("onboarding.rescan")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }
}
