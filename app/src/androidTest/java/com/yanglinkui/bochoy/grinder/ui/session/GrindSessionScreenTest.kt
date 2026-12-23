package com.yanglinkui.bochoy.grinder.ui.session

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.yanglinkui.bochoy.grinder.completeSlide
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.BootCommand
import com.yanglinkui.bochoy.grinder.core.ble.CrystalGATT.Characteristic
import com.yanglinkui.bochoy.grinder.core.ble.FakeGattTransport
import com.yanglinkui.bochoy.grinder.core.ble.GrindParameters as BleGrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.Phase
import com.yanglinkui.bochoy.grinder.session.GrindSessionCoordinator.SessionFailure
import com.yanglinkui.bochoy.grinder.session.SessionRecordSink
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GrindSessionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var fixture: Fixture? = null

    @After
    fun tearDown() {
        fixture?.close()
        fixture = null
    }

    @Test
    fun preparationAutoSyncsOnceWithoutAutoStartAndSlideStartsGrinding() {
        val f = newFixture()
        f.transport.installNormalReactions(startOnCommand = true)
        var quickCaptureCalls = 0
        var exits = 0

        runBlocking {
            f.coordinator.connect()
            f.coordinator.beginPreparation(plan(count = 1), context)
        }
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindSessionScreen(
                    coordinator = f.coordinator,
                    drinkName = "Latte",
                    profileName = "Daily",
                    beanNames = listOf("Yirgacheffe"),
                    grinderName = "CRYSTAL",
                    onExit = { exits++ },
                    onOpenQuickCapture = { quickCaptureCalls++ },
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.ReadyToStart
        }
        composeRule.onNodeWithTag("screen.ready").assertIsDisplayed()
        composeRule.onNodeWithTag("ready.parameters.complete").assertIsDisplayed()
        composeRule.onNodeWithTag("prototype.back").assertIsDisplayed()

        // Auto-sync pushed exactly once; no SMART_START without an explicit user gesture.
        assertEquals(1, f.transport.bootWrites(BootCommand.APPLY_TARGET).size)
        assertEquals(0, f.transport.bootWrites(BootCommand.SMART_START).size)

        composeRule.onNodeWithTag("slide.start.handle").completeSlide()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.Grinding
        }

        composeRule.onNodeWithTag("prototype.back").assertDoesNotExist()
        composeRule.onNodeWithTag("screen.session").assertIsDisplayed()
        composeRule.onNodeWithTag("session.elapsed.value").assertIsDisplayed()
        composeRule.onNodeWithText("Latte").assertIsDisplayed()
        composeRule.onNodeWithText("Daily · Yirgacheffe").assertIsDisplayed()
        composeRule.onNodeWithText("830").assertIsDisplayed()
        composeRule.onNodeWithText("1200").assertIsDisplayed()
        composeRule.onNodeWithText("88").assertIsDisplayed()
        composeRule.onNodeWithTag("slide.stop.handle").assertIsDisplayed()
        assertEquals(1, f.transport.bootWrites(BootCommand.SMART_START).size)
        assertEquals(0, quickCaptureCalls)
        assertEquals(0, exits)
    }

    @Test
    fun startingHidesBackNavigation() {
        val f = newFixture()
        f.transport.installNormalReactions(startOnCommand = false)

        runBlocking {
            f.coordinator.connect()
            f.coordinator.beginPreparation(plan(count = 1), context)
        }
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindSessionScreen(
                    coordinator = f.coordinator,
                    drinkName = "Latte",
                    profileName = "Daily",
                    beanNames = emptyList(),
                    grinderName = "CRYSTAL",
                    onExit = {},
                    onOpenQuickCapture = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.ReadyToStart
        }
        composeRule.onNodeWithTag("slide.start.accessible").assertDoesNotExist()

        runBlocking { f.coordinator.start() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase == Phase.Starting
        }
        composeRule.onNodeWithTag("prototype.back").assertDoesNotExist()
        composeRule.onNodeWithTag("screen.ready").assertIsDisplayed()
    }

    @Test
    fun physicalOriginGrindingHidesAppStop() {
        val f = newFixture()
        f.transport.installNormalReactions()

        runBlocking {
            f.coordinator.connect()
            f.coordinator.beginPreparation(plan(count = 1), context)
        }
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindSessionScreen(
                    coordinator = f.coordinator,
                    drinkName = "Latte",
                    profileName = "Daily",
                    beanNames = emptyList(),
                    grinderName = "CRYSTAL",
                    onExit = {},
                    onOpenQuickCapture = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.ReadyToStart
        }

        composeRule.runOnUiThread {
            f.transport.setReadValue(Characteristic.SYSTEM_STATE, 1)
            f.transport.simulateNotification(Characteristic.SYSTEM_STATE, 1)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.isPhysicalSessionActive
        }

        // Frozen iOS keeps a single-step physical run on Ready and exposes no app motor controls.
        assertTrue(f.coordinator.state.value.phase is Phase.ReadyToStart)
        composeRule.onNodeWithTag("screen.ready").assertIsDisplayed()
        composeRule.onNodeWithTag("ready.deviceStatus").assertTextEquals(
            InstrumentationRegistry.getInstrumentation().targetContext.getString(
                R.string.ready_physical_grinding,
            ),
        )
        composeRule.onNodeWithTag("screen.session").assertDoesNotExist()
        composeRule.onNodeWithTag("slide.stop").assertDoesNotExist()
        composeRule.onNodeWithTag("slide.start").assertDoesNotExist()
        composeRule.onNodeWithTag("prototype.back").assertIsDisplayed()
        assertEquals(0, f.transport.bootWrites(BootCommand.STOP).size)
    }

    @Test
    fun multiStepAbandonConfirmsWithoutStopAndShowsIncompleteCompletion() {
        val f = newFixture(recordingEnabled = false)
        f.transport.installNormalReactions(startOnCommand = true)
        var exits = 0

        runBlocking {
            f.coordinator.connect()
            f.coordinator.beginPreparation(plan(count = 2), context)
        }
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindSessionScreen(
                    coordinator = f.coordinator,
                    drinkName = "Latte",
                    profileName = "Daily",
                    beanNames = emptyList(),
                    grinderName = "CRYSTAL",
                    onExit = { exits++ },
                    onOpenQuickCapture = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.ReadyToStart
        }
        composeRule.onNodeWithTag("multi.stepProgress").assertIsDisplayed()

        composeRule.onNodeWithTag("slide.start.handle").completeSlide()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.Grinding
        }
        composeRule.onNodeWithText(
            InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.multi_do_not_quit),
        ).assertIsDisplayed()

        // Step 1 finishes naturally -> 3s stable-idle wait before step 2.
        composeRule.runOnUiThread {
            f.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
            f.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase == Phase.Idle &&
                f.coordinator.state.value.multiStepRun?.hasStarted == true
        }
        composeRule.onNodeWithTag("screen.ready").assertIsDisplayed()
        composeRule.onNodeWithTag("prototype.back").assertIsDisplayed()

        composeRule.onNodeWithTag("prototype.back").performClick()
        composeRule.onNodeWithTag("prototype.confirmation").assertIsDisplayed()
        composeRule.onNodeWithTag("multi.endRemaining.confirm").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase == Phase.CompletedWithoutRecord
        }
        composeRule.onNodeWithTag("session.completed").assertIsDisplayed()
        composeRule.onNodeWithTag("multi.completed.progress").assertIsDisplayed()
        assertEquals(0, f.transport.bootWrites(BootCommand.STOP).size)

        composeRule.onNodeWithTag("session.completed.back").performClick()
        composeRule.runOnIdle {
            assertEquals(Phase.Idle, f.coordinator.state.value.phase)
            assertEquals(1, exits)
        }
    }

    @Test
    fun recordedCompletionDelegatesToOnOpenQuickCaptureOnce() {
        val f = newFixture()
        f.transport.installNormalReactions(startOnCommand = true)
        val opened = mutableListOf<GrindRecord>()

        runBlocking {
            f.coordinator.connect()
            f.coordinator.beginPreparation(plan(count = 1), context)
        }
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindSessionScreen(
                    coordinator = f.coordinator,
                    drinkName = "Latte",
                    profileName = "Daily",
                    beanNames = emptyList(),
                    grinderName = "CRYSTAL",
                    onExit = {},
                    onOpenQuickCapture = { opened.add(it) },
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.ReadyToStart
        }
        composeRule.onNodeWithTag("slide.start.handle").completeSlide()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase is Phase.Grinding
        }
        composeRule.runOnUiThread {
            f.transport.setReadValue(Characteristic.SYSTEM_STATE, 0)
            f.transport.simulateNotification(Characteristic.SYSTEM_STATE, 0)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            opened.size == 1 && !f.coordinator.state.value.showsQuickCapture
        }
        assertEquals(1, f.records.size)
        assertEquals(f.records.single().id, opened.single().id)
        assertTrue(opened.single().pending)
    }

    @Test
    fun largeFontScaleKeepsPreparationActionsAccessible() {
        composeRule.setContent {
            BochoyGrinderTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = LocalDensity.current.density,
                        fontScale = 2.0f,
                    ),
                ) {
                    PreparationReadyContent(
                        model = SessionScreenModel.Preparation(
                            drinkName = "Latte",
                            profileName = "Daily",
                            beanNames = listOf("Yirgacheffe"),
                            grinderName = "CRYSTAL",
                            currentStep = GrindStep.DEFAULT,
                            pushedParameters = ParameterTriplet(830, 1200, 88),
                            stepProgress = null,
                            showDoNotQuit = false,
                            heading = PreparationHeading(R.string.ready_sync_failed_heading),
                            hintRes = R.string.ready_sync_failed_hint,
                            nextSyncAtMillis = null,
                            deviceStatus = DeviceStatusPresentation(
                                R.string.push_not_in_place,
                                DeviceStatusPresentation.Tone.Danger,
                            ),
                            isReadyForStart = false,
                            hasVerifiedParameters = false,
                            hasFailure = true,
                            isConnected = true,
                            showUnknownSystemState = false,
                            awaitingContinuation = false,
                            canContinue = false,
                            canResync = true,
                            showStartControls = true,
                            showPhysicalStartPrompt = false,
                            backAction = GrindSessionCoordinator.PreparationBackAction.CancelPreparation,
                            startError = null,
                        ),
                        onCancelPreparation = {},
                        onConfirmAbandon = {},
                        onContinue = {},
                        onResync = {},
                        onStart = {},
                        onAcknowledgeStartError = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("prototype.back").assertIsDisplayed()
        composeRule.onNodeWithTag("ready.retry").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("slide.start.track").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("slide.start.accessible").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun failureMapsToExistingResourcesInReadyCard() {
        val f = newFixture()
        f.transport.installNormalReactions(updateServoReadback = false)
        runBlocking {
            f.coordinator.connect()
            f.coordinator.beginPreparation(plan(count = 1), context)
        }
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindSessionScreen(
                    coordinator = f.coordinator,
                    drinkName = "Latte",
                    profileName = "Daily",
                    beanNames = emptyList(),
                    grinderName = "CRYSTAL",
                    onExit = {},
                    onOpenQuickCapture = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            f.coordinator.state.value.phase ==
                Phase.Failure(SessionFailure.PushNotInPlace)
        }
        composeRule.onNodeWithText(
            InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.push_not_in_place),
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("ready.retry").assertIsDisplayed()
    }

    @Test
    fun pushUnconfirmedUsesReadOnlyRecheckAndConnectionRemainsPending() {
        val parameters = BleGrindParameters(830, 1200, 88)
        val model = resolveSessionScreenModel(
            GrindSessionCoordinator.State(
                phase = Phase.Failure(SessionFailure.PushUnconfirmed),
                isConnected = false,
                pushedParameters = parameters,
                preparedStep = GrindStep.DEFAULT,
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        var rechecks = 0
        var resyncs = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                PreparationReadyContent(
                    model = model,
                    onCancelPreparation = {},
                    onConfirmAbandon = {},
                    onContinue = {},
                    onResync = { resyncs++ },
                    onRecheck = { rechecks++ },
                    onStart = {},
                    onAcknowledgeStartError = {},
                )
            }
        }

        composeRule.onNodeWithTag("ready.connection.pending").assertIsDisplayed()
        composeRule.onNodeWithTag("ready.connection.failed").assertDoesNotExist()
        composeRule.onNodeWithTag("ready.recheck").performClick()
        composeRule.runOnIdle {
            assertEquals(1, rechecks)
            assertEquals(0, resyncs)
        }
        composeRule.onNodeWithTag("ready.retry").assertDoesNotExist()
    }

    @Test
    fun offlineVerifiedReadyAllowsOnlyManualStart() {
        val parameters = BleGrindParameters(830, 1200, 88)
        val model = resolveSessionScreenModel(
            GrindSessionCoordinator.State(
                phase = Phase.ReadyToStart(parameters),
                isConnected = false,
                pushedParameters = parameters,
                preparedStep = GrindStep.DEFAULT,
            ),
            "Latte",
        ) as SessionScreenModel.Preparation
        var starts = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                PreparationReadyContent(
                    model = model,
                    onCancelPreparation = {},
                    onConfirmAbandon = {},
                    onContinue = {},
                    onResync = {},
                    onStart = { starts++ },
                    onAcknowledgeStartError = {},
                )
            }
        }

        composeRule.runOnIdle { assertEquals(0, starts) }
        composeRule.onNodeWithTag("slide.start.accessible").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(1, starts) }
    }

    @Test
    fun grindingRecoveryAndStopErrorsStayInlineWithoutLeavingSession() {
        val startedAt = Instant.parse("2026-01-01T00:00:10Z")
        var stopAttempts = 0
        var rechecks = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                GrindingSessionContent(
                    model = SessionScreenModel.Grinding(
                        startedAt = startedAt,
                        drinkName = "Latte",
                        profileName = "Daily",
                        beanNames = emptyList(),
                        grinderName = "CRYSTAL",
                        pushedParameters = null,
                        stepProgress = null,
                        showDoNotQuit = false,
                        canStopFromApp = true,
                        stopMessageRes = R.string.session_stop_message,
                        sessionResultError = SessionFailure.SessionUnconfirmed,
                    ),
                    onStop = {
                        stopAttempts++
                        if (stopAttempts == 1) error("stop transport failed")
                    },
                    onRecheck = { rechecks++ },
                    showAccessibleStopButton = true,
                )
            }
        }

        composeRule.onNodeWithTag("session.recheck").performClick()
        composeRule.runOnIdle { assertEquals(1, rechecks) }
        composeRule.onNodeWithTag("slide.stop.accessible").performClick()
        composeRule.onNodeWithTag("session.stop.error").assertIsDisplayed()
        composeRule.onNodeWithTag("screen.session").assertIsDisplayed()

        composeRule.onNodeWithTag("slide.stop.accessible").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("session.stop.error").assertDoesNotExist()
        assertEquals(2, stopAttempts)
    }

    private val context = RecordFactory.ConfigContext(
        configName = "Daily",
        drinkName = "Latte",
        grinderName = "CRYSTAL",
        referenceDoseGrams = 18.0,
    )

    private fun plan(count: Int) = GrindStepPlan.of(
        List(count) { index -> GrindStep.DEFAULT.copy(grind = 830 + index * 10) },
    )

    private fun newFixture(recordingEnabled: Boolean = true): Fixture {
        val transport = FakeGattTransport()
        val records = mutableListOf<GrindRecord>()
        val coordinator = GrindSessionCoordinator(
            transport = transport,
            recordSink = SessionRecordSink { record -> records.add(record); record },
            contextProvider = { context },
            isRecordingEnabled = { recordingEnabled },
            stepDelay = 150.milliseconds,
            pollDelay = 30.milliseconds,
        )
        return Fixture(transport, coordinator, records).also { fixture = it }
    }

    private fun FakeGattTransport.installNormalReactions(
        updateServoReadback: Boolean = true,
        startOnCommand: Boolean = false,
    ) {
        setOnWrite { characteristic, value ->
            when (characteristic) {
                Characteristic.TARGET_ANGLE -> if (updateServoReadback) {
                    setReadValue(Characteristic.SERVO_ANGLE, value)
                }
                Characteristic.MOTOR_RPM -> setReadValue(Characteristic.MOTOR_RPM, value)
                Characteristic.FEED_RPM -> setReadValue(Characteristic.FEED_RPM, value)
                Characteristic.BOOT_SIGN -> when (value) {
                    BootCommand.APPLY_TARGET.rawValue -> {
                        setReadValue(Characteristic.SYSTEM_STATE, 1)
                        simulateNotification(Characteristic.SYSTEM_STATE, 1)
                        setReadValue(Characteristic.SYSTEM_STATE, 0)
                        simulateNotification(Characteristic.SYSTEM_STATE, 0)
                    }
                    BootCommand.SMART_START.rawValue -> if (startOnCommand) {
                        setReadValue(Characteristic.SYSTEM_STATE, 1)
                        simulateNotification(Characteristic.SYSTEM_STATE, 1)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun FakeGattTransport.bootWrites(command: BootCommand) =
        operations().filter {
            it == FakeGattTransport.Operation.Write(Characteristic.BOOT_SIGN, command.rawValue)
        }

    private data class Fixture(
        val transport: FakeGattTransport,
        val coordinator: GrindSessionCoordinator,
        val records: MutableList<GrindRecord>,
    ) {
        fun close() {
            coordinator.close()
            transport.close()
        }
    }
}
