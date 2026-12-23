package com.yanglinkui.bochoy.grinder

import android.Manifest
import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.NewProfileDraft
import com.yanglinkui.bochoy.grinder.domain.RecordOrigin
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class DemoGrindFlowTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val application: BochoyGrinderApp
        get() = composeRule.activity.application as BochoyGrinderApp

    @Before
    fun prepareDemo() {
        assumeTrue(BuildConfig.DEMO_MODE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand(
                    "pm grant ${composeRule.activity.packageName} ${Manifest.permission.BLUETOOTH_CONNECT}",
                ).close()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val packageName = composeRule.activity.packageName
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("pm grant $packageName ${Manifest.permission.POST_NOTIFICATIONS}")
                .close()
        }
        runBlocking {
            application.container.preferences.acknowledgeSafetyUse()
            application.container.preferences.setOnboardingResolved()
            application.container.preferences.setAppControlDisabled(false)
            application.container.preferences.setRecordingEnabled(true)
        }
        composeRule.activityRule.scenario.recreate()
    }

    @Test
    fun manualStartAndStopCreateRecordFromRealFakeStateTransitions() {
        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        val profile = runBlocking {
            kotlinx.coroutines.withTimeout(10_000) {
                application.container.repository.profiles.first { profiles ->
                    profiles.any { it.name == DemoSeed.PROFILE_NAME }
                }.first { it.name == DemoSeed.PROFILE_NAME }
            }
        }
        val initialRecordIds = runBlocking {
            application.container.repository.records.first().map { it.id }.toSet()
        }

        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("drink.row.content.${profile.drinkId}").performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("profile.card.${profile.id}"))
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("parameter.send"))
        composeRule.waitUntil(timeoutMillis = 10_000) {
            runCatching {
                composeRule.onNodeWithTag("parameter.send").assertIsEnabled()
            }.isSuccess
        }
        composeRule.onNodeWithTag("parameter.send").performScrollTo().performClick()

        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.ready"), timeoutMillis = 10_000)
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("slide.start.handle").fetchSemanticsNodes().any {
                SemanticsActions.OnClick in it.config
            }
        }
        composeRule.onNodeWithTag("slide.start.handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.session"), timeoutMillis = 10_000)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("slide.stop.handle").fetchSemanticsNodes().any {
                SemanticsActions.OnClick in it.config
            }
        }
        composeRule.onNodeWithTag("slide.stop.handle").performSemanticsAction(SemanticsActions.OnClick)

        awaitQuickCapture(initialRecordIds)
        val newRecords = runBlocking {
            application.container.repository.records.first().filter { it.id !in initialRecordIds }
        }
        assertEquals(1, newRecords.size)
        val record = newRecords.single()
        assertEquals(RecordOrigin.appSession, record.origin)
        assertEquals(DemoSeed.PROFILE_NAME, record.configName)
        assertEquals(DemoSeed.DRINK_NAME, record.drinkName)
        assertEquals(DemoSeed.LATTE_STEP.grind, record.grind)
        assertEquals(DemoSeed.LATTE_STEP.motor, record.motor)
        assertEquals(DemoSeed.LATTE_STEP.feed, record.feed)
        assertTrue(record.manuallyStopped)
        assertTrue(record.pending)
        assertTrue(record.endedAt >= record.startedAt)

        composeRule.onNodeWithTag("quickCapture.skip").performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.records"))
    }

    @Test
    fun twoStepRunWaitsForRealIdleAndCreatesOneAggregateRecord() {
        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        val profile = runBlocking {
            kotlinx.coroutines.withTimeout(10_000) {
                val repository = application.container.repository
                val drink = repository.drinks.first { drinks ->
                    drinks.any { it.name == DemoSeed.DRINK_NAME }
                }.first { it.name == DemoSeed.DRINK_NAME }
                repository.addProfile(
                    NewProfileDraft(
                        name = "E2E 两段 ${System.currentTimeMillis()}",
                        beanIds = emptyList(),
                        grinderId = DemoSeed.DEMO_GRINDER_ID,
                        stepPlan = GrindStepPlan.of(
                            listOf(
                                GrindStep(830, 1200, 88, 18.0),
                                GrindStep(900, 1100, 80, null),
                            ),
                        ),
                    ),
                    drink.id,
                )
            }
        }
        val initialRecordIds = runBlocking {
            application.container.repository.records.first().map { it.id }.toSet()
        }

        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("drink.row.content.${profile.drinkId}").performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("profile.card.${profile.id}"))
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("parameter.send"))
        composeRule.waitUntil(timeoutMillis = 10_000) {
            runCatching {
                composeRule.onNodeWithTag("parameter.send").assertIsEnabled()
            }.isSuccess
        }
        composeRule.onNodeWithTag("parameter.send").performScrollTo().performClick()
        awaitEnabledSlide("slide.start.handle", 10_000)
        composeRule.onNodeWithTag("slide.start.handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.session"), timeoutMillis = 10_000)

        // DemoGrinderDevice returns to idle after its fake 8-second session. The next step must
        // still pass the coordinator's 3-second stable-idle gate and another manual start.
        awaitEnabledSlide("slide.start.handle", 20_000)
        composeRule.onNodeWithTag("slide.start.handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.session"), timeoutMillis = 10_000)
        awaitEnabledSlide("slide.stop.handle", 5_000)
        composeRule.onNodeWithTag("slide.stop.handle").performSemanticsAction(SemanticsActions.OnClick)

        awaitQuickCapture(initialRecordIds)
        val newRecords = runBlocking {
            application.container.repository.records.first().filter { it.id !in initialRecordIds }
        }
        assertEquals(1, newRecords.size)
        val record = newRecords.single()
        assertEquals(profile.name, record.configName)
        assertEquals(2, record.plannedStepCount)
        assertEquals(2, record.stepSnapshots.size)
        assertEquals(900, record.stepSnapshots[1].step.grind)
        assertTrue(record.stepSnapshots.all { it.origin == SessionOrigin.appInitiated })
        assertEquals(RunStatus.incomplete, record.runStatus)
        assertTrue(record.manuallyStopped)
        composeRule.onNodeWithTag("quickCapture.skip").performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.records"))
    }

    private fun awaitQuickCapture(initialRecordIds: Set<java.util.UUID>) {
        try {
            composeRule.waitUntilExactlyOneExists(hasTestTag("quickCapture.header"), timeoutMillis = 10_000)
        } catch (error: Throwable) {
            val session = application.container.connections.activeCoordinator.value?.state?.value
            val pendingRecord = application.container.connections.state.value.quickCaptureRecord
            val records = runBlocking { application.container.repository.records.first() }
            val newRecords = records.filter { it.id !in initialRecordIds }
            throw AssertionError(
                "Quick capture missing: phase=${session?.phase}, shows=${session?.showsQuickCapture}, " +
                    "completed=${session?.completedRecord?.id}, pending=${pendingRecord?.id}, " +
                    "newRecords=${newRecords.map { it.id }}",
            ).apply { initCause(error) }
        }
    }

    private fun awaitEnabledSlide(tag: String, timeoutMillis: Long) {
        composeRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().any {
                SemanticsActions.OnClick in it.config
            }
        }
    }
}
