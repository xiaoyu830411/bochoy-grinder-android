package com.yanglinkui.bochoy.grinder

import android.Manifest
import android.os.Build
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real-variant gate behavior only. No grinder is connected or started by this test. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class RealFirstLaunchTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun resetRealGates() {
        assumeFalse(BuildConfig.DEMO_MODE)
        val application = composeRule.activity.application as BochoyGrinderApp
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        permissions.forEach { permission ->
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("pm grant ${composeRule.activity.packageName} $permission")
                .close()
        }
        runBlocking {
            application.container.repository.grinders.first().forEach {
                application.container.repository.deleteGrinder(it.id)
            }
            application.container.preferences.setSafetyAcknowledgedVersion(0)
            application.container.preferences.setOnboardingResolved(false)
        }
        composeRule.activityRule.scenario.recreate()
    }

    @Test
    fun safetyThenSkippablePairingLeadsToEmptyRealLibrary() {
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.safety"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("safety.acknowledge").performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.onboarding"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("onboarding.skip").performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.drinks"), timeoutMillis = 10_000)
        composeRule.onNodeWithText(DemoSeed.DRINK_NAME).assertDoesNotExist()
        val application = composeRule.activity.application as BochoyGrinderApp
        assertTrue(runBlocking { application.container.repository.drinks.first().isEmpty() })
        assertTrue(runBlocking { application.container.repository.records.first().isEmpty() })
    }
}
