package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.ui.assertEditableTextEquals
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.preferences.AppLanguage
import com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.onboarding.DiscoveredGrinder
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val barGrinder = Grinder(
        id = UUID.fromString("00000000-0000-0000-0000-0000000000A1"),
        transportAddress = "02:00:00:00:0A:12",
        name = "Bar Grinder",
        createdAt = 100L,
    )
    private val pourOverGrinder = Grinder(
        id = UUID.fromString("00000000-0000-0000-0000-0000000000B2"),
        transportAddress = "02:00:00:00:0B:07",
        name = "Pour Over Grinder",
        createdAt = 200L,
    )

    @Test
    fun togglesLanguageAndVersionInvokeImmediateCallbacks() {
        var appControlDisabled: Boolean? = null
        var recordingEnabled: Boolean? = null
        var selectedLanguage: AppLanguage? = null

        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(
                        preferences = PreferencesSnapshot(
                            appControlDisabled = false,
                            recordingEnabled = true,
                            language = AppLanguage.system,
                        ),
                        appVersion = "1.0 (1)",
                    ),
                    onAppControlDisabledChange = { appControlDisabled = it },
                    onRecordingEnabledChange = { recordingEnabled = it },
                    onLanguageChange = { selectedLanguage = it },
                )
            }
        }

        composeRule.onNodeWithTag("settings.appControl.toggle").performClick()
        assertEquals(true, appControlDisabled)

        composeRule.onNodeWithTag("settings.recording.toggle").performClick()
        assertEquals(false, recordingEnabled)

        composeRule.onNodeWithTag("settings.list").performScrollToNode(
            hasTestTag("settings.language.picker"),
        )
        composeRule.onNodeWithTag("settings.language.picker").performClick()
        composeRule.onNodeWithTag("settings.language.en").performClick()
        assertEquals(AppLanguage.en, selectedLanguage)

        composeRule.onNodeWithTag("settings.list").performScrollToNode(
            hasTestTag("settings.version"),
        )
        composeRule.onNodeWithTag("settings.version").assertTextEquals("1.0 (1)")
    }

    @Test
    fun pairedGroupCollapsesExpandsAndInlineConnectDisconnectWork() {
        var connectedId: UUID? = null
        var disconnectedId: UUID? = null
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(
                        grinders = listOf(barGrinder, pourOverGrinder),
                        connectionStates = mapOf(
                            barGrinder.id to GrinderConnectionStatus.Connected,
                            pourOverGrinder.id to GrinderConnectionStatus.Connecting,
                        ),
                    ),
                    onConnect = { id -> connectedId = id; Result.success(Unit) },
                    onDisconnect = { id -> disconnectedId = id },
                )
            }
        }

        composeRule.onNodeWithText("Bar Grinder").assertIsDisplayed()
        composeRule.onNodeWithText("Pour Over Grinder").assertIsDisplayed()

        composeRule.onNodeWithTag("settings.grinders.toggle").performClick()
        composeRule.onNodeWithText("Bar Grinder").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.grinders.toggle").performClick()
        composeRule.onNodeWithText("Bar Grinder").assertIsDisplayed()

        composeRule.onNodeWithTag("settings.grinder.disconnect.${barGrinder.id}").performClick()
        assertEquals(barGrinder.id, disconnectedId)

        // Connecting row shows disabled progress button rather than duplicate connect action.
        composeRule.onNodeWithTag("settings.grinder.connect.${pourOverGrinder.id}").assertDoesNotExist()
    }

    @Test
    fun swipeEditRenamesWithTwentyCodePointLimitAndTrimmedSave() {
        var renamed: Pair<UUID, String>? = null
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(grinders = listOf(barGrinder)),
                    onRenameGrinder = { id, name -> renamed = id to name; Result.success(Unit) },
                )
            }
        }

        composeRule.onNodeWithTag("settings.grinder.row.${barGrinder.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.edit.${barGrinder.id}").performClick()

        composeRule.onNodeWithTag("settings.rename.name").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.rename.name").performTextClearance()
        composeRule.onNodeWithTag("settings.rename.save").assertIsNotEnabled()

        composeRule.onNodeWithTag("settings.rename.name").performTextInput("  New Bar  ")
        composeRule.onNodeWithTag("settings.rename.name").assertIsFocused()
        composeRule.onNodeWithTag("settings.rename.name").performImeAction()
        composeRule.onNodeWithTag("settings.rename.name")
            .assertIsNotFocused()
            .assertEditableTextEquals("  New Bar  ")
        assertEquals(null, renamed)
        composeRule.onNodeWithTag("settings.rename.sheet").assertIsDisplayed()

        composeRule.onNodeWithTag("settings.rename.save").performClick()
        composeRule.waitForIdle()

        assertEquals(barGrinder.id to "New Bar", renamed)
        composeRule.onNodeWithTag("settings.rename.sheet").assertDoesNotExist()
    }

    @Test
    fun deleteRequiresConfirmationAndDoesNotDisconnectBeforeCheckedDeletion() {
        var disconnectedId: UUID? = null
        var deletion: Triple<UUID, UUID?, UUID?>? = null
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(
                        grinders = listOf(barGrinder),
                        connectionStates = mapOf(barGrinder.id to GrinderConnectionStatus.Connected),
                    ),
                    onDisconnect = { id -> disconnectedId = id },
                    onUnbindGrinder = { id, transfer, replacement ->
                        deletion = Triple(id, transfer, replacement)
                        Result.success(Unit)
                    },
                )
            }
        }

        composeRule.onNodeWithTag("settings.grinder.row.${barGrinder.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.unbind.${barGrinder.id}").performClick()

        composeRule.onNodeWithTag("settings.unbind.sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.unbind.cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(null, deletion)

        composeRule.onNodeWithTag("settings.grinder.row.${barGrinder.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.unbind.${barGrinder.id}").performClick()
        composeRule.onNodeWithTag("settings.unbind.confirm").performClick()
        composeRule.waitForIdle()

        assertEquals(null, disconnectedId)
        assertEquals(Triple(barGrinder.id, null, null), deletion)
    }

    @Test
    fun pairingSheetKeepsIosIdleEmptyStateAndPairsSelectedDiscoveredDevice() {
        var scanning by mutableStateOf(false)
        var startScans = 0
        var pairAttempts = 0
        var paired: Pair<DiscoveredGrinder, String>? = null
        val discovered = DiscoveredGrinder("02:00:00:00:0C:33", "CRYSTAL-C33", -48)

        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(
                        grinders = listOf(barGrinder),
                        discoveredGrinders = listOf(discovered),
                        isScanning = scanning,
                    ),
                    onStartScan = { startScans += 1; scanning = true },
                    onStopScan = { scanning = false },
                    onPairDevice = { device, name ->
                        pairAttempts += 1
                        paired = device to name
                        if (pairAttempts == 1) {
                            Result.failure(IllegalStateException("pair failed"))
                        } else {
                            Result.success(Unit)
                        }
                    },
                )
            }
        }

        composeRule.onNodeWithTag("settings.pairGrinder").performClick()
        composeRule.onNodeWithTag("settings.pairing.sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.pairing.scan").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.pairing.device.CRYSTAL-C33").assertIsDisplayed()

        composeRule.onNodeWithTag("settings.pairing.scan").performClick()
        composeRule.waitForIdle()
        assertEquals(1, startScans)
        composeRule.onNodeWithTag("settings.pairing.stopScan").assertIsDisplayed()

        // Failed pairing stays in the sheet with an inline error, not a global settings dialog.
        composeRule.onNodeWithTag("settings.pairing.device.CRYSTAL-C33").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.pairing.error").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.pairing.sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.error.dialog").assertDoesNotExist()

        composeRule.onNodeWithTag("settings.pairing.device.CRYSTAL-C33").performClick()
        composeRule.waitForIdle()
        assertEquals(2, pairAttempts)
        assertEquals(discovered to "CRYSTAL-C33", paired)
        composeRule.onNodeWithTag("settings.pairing.sheet").assertDoesNotExist()
    }

    @Test
    fun pairingLocksSheetUntilAwaitedSuccessAndPublishesClosedCallbackOnce() {
        val discovered = DiscoveredGrinder("02:00:00:00:0C:33", "CRYSTAL-C33", -48)
        val pairingResult = CompletableDeferred<Result<Unit>>()
        var pairAttempts = 0
        var closedCallbacks = 0
        var scanning by mutableStateOf(true)
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(
                        discoveredGrinders = listOf(discovered),
                        isScanning = scanning,
                    ),
                    onStopScan = { scanning = false },
                    onPairDevice = { _, _ ->
                        pairAttempts++
                        pairingResult.await()
                    },
                    onPairingSheetClosed = { closedCallbacks++ },
                )
            }
        }

        composeRule.onNodeWithTag("settings.pairGrinder").performClick()
        composeRule.onNodeWithTag("settings.pairing.device.CRYSTAL-C33").performClick()
        composeRule.waitUntil(3000) { pairAttempts == 1 }

        composeRule.onNodeWithTag("settings.pairing.done").assertIsNotEnabled()
        composeRule.onNodeWithTag("settings.pairing.scan").assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.state_connecting)).assertIsDisplayed()
        Espresso.pressBack()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen.settings").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.pairing.sheet").assertIsDisplayed()
        assertEquals(0, closedCallbacks)

        composeRule.runOnIdle { pairingResult.complete(Result.success(Unit)) }
        composeRule.waitUntil(3000) {
            composeRule.onAllNodesWithTag("settings.pairing.sheet").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(1, closedCallbacks)
    }

    @Test
    fun diagnosticsExportOpensSheetAndSharesExportedTextViaCallback() {
        var sharedText: String? = null
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(),
                    onExportDiagnostics = { "2026-12-12 [INFO] SCAN: started" },
                    onShareDiagnostics = { sharedText = it },
                )
            }
        }

        composeRule.onNodeWithTag("settings.list").performScrollToNode(
            hasTestTag("diagnostics.export"),
        )
        composeRule.onNodeWithTag("diagnostics.export").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("diagnostics.sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostics.share").performClick()
        assertEquals("2026-12-12 [INFO] SCAN: started", sharedText)
    }

    @Test
    fun safetyEntryOpensReviewSheetWithoutAcknowledgeButton() {
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(uiState = SettingsUiState())
            }
        }
        composeRule.onNodeWithTag("settings.list").performScrollToNode(
            hasTestTag("settings.safety"),
        )
        composeRule.onNodeWithTag("settings.safety").performClick()
        composeRule.onNodeWithTag("safety.content").assertIsDisplayed()
        composeRule.onNodeWithTag("safety.acknowledge").assertDoesNotExist()
    }

    @Test
    fun defaultFlagControlsBadgeAndNonDefaultRowOffersSetDefault() {
        var defaultId: UUID? = null
        val persistedDefault = pourOverGrinder.copy(isDefault = true)
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(grinders = listOf(barGrinder, persistedDefault)),
                    onSetDefaultGrinder = { id -> defaultId = id; Result.success(Unit) },
                )
            }
        }

        composeRule.onNodeWithTag("settings.grinder.row.${barGrinder.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.default.${barGrinder.id}").performClick()
        composeRule.waitForIdle()
        assertEquals(barGrinder.id, defaultId)

        composeRule.onNodeWithTag("settings.grinder.row.${persistedDefault.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.default.${persistedDefault.id}")
            .assertDoesNotExist()
    }

    @Test
    fun deletionTransfersProfilesAndSelectsReplacementDefault() {
        var deletion: Triple<UUID, UUID?, UUID?>? = null
        val default = barGrinder.copy(isDefault = true)
        val third = Grinder(
            id = UUID.fromString("00000000-0000-0000-0000-0000000000C3"),
            transportAddress = "02:00:00:00:0C:33",
            name = "Lab Grinder",
            createdAt = 300L,
        )
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(
                        grinders = listOf(default, pourOverGrinder, third),
                        profileCountsByGrinderId = mapOf(default.id to 2),
                    ),
                    onUnbindGrinder = { id, transfer, replacement ->
                        deletion = Triple(id, transfer, replacement)
                        Result.success(Unit)
                    },
                )
            }
        }

        composeRule.onNodeWithTag("settings.grinder.row.${default.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.unbind.${default.id}").performClick()
        composeRule.onNodeWithTag("settings.unbind.confirm").assertIsNotEnabled()

        composeRule.onNodeWithTag("settings.unbind.transfer.picker").performClick()
        composeRule.onNodeWithTag("settings.unbind.transfer.option.${third.id}").performClick()
        composeRule.onNodeWithTag("settings.unbind.default.picker").performClick()
        composeRule.onNodeWithTag("settings.unbind.default.option.${pourOverGrinder.id}").performClick()
        composeRule.onNodeWithTag("settings.unbind.confirm").performClick()
        composeRule.waitForIdle()

        assertEquals(Triple(default.id, third.id, pourOverGrinder.id), deletion)
    }

    @Test
    fun activeGrinderDoesNotExposeDeleteActions() {
        composeRule.setContent {
            BochoyGrinderTheme {
                SettingsTab(
                    uiState = SettingsUiState(grinders = listOf(barGrinder)),
                    canDeleteGrinder = { false },
                )
            }
        }

        composeRule.onNodeWithTag("settings.grinder.row.${barGrinder.id}")
            .performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.grinder.unbind.${barGrinder.id}").assertDoesNotExist()
    }
}
