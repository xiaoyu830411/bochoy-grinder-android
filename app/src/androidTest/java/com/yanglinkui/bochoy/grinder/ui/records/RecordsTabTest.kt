package com.yanglinkui.bochoy.grinder.ui.records

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.ui.assertEditableTextEquals
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.local.DomainConverters
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.GrindRecord
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.RecordOrigin
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RecordsTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: BochoyDatabase
    private lateinit var photoStore: PhotoStore
    private lateinit var repo: LibraryRepository
    private val contentVisible = mutableStateOf(true)
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        contentVisible.value = true
        db = Room.inMemoryDatabaseBuilder(context, BochoyDatabase::class.java)
            .addTypeConverter(DomainConverters())
            .build()
        photoStore = PhotoStore(Files.createTempDirectory("records-ui-photos").toFile())
        repo = LibraryRepository(db, photoStore)
    }

    @After
    fun tearDown() {
        // Dispose active Room flow collectors before closing the in-memory database.
        contentVisible.value = false
        composeRule.waitForIdle()
        db.close()
        photoStore.kindDirectory(PhotoStore.PhotoKind.Bean).parentFile?.deleteRecursively()
    }

    private fun launchRecords(
        recordingEnabled: Boolean = true,
        quickCaptureRecordId: java.util.UUID? = null,
    ) {
        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    RecordsTab(
                        repository = repo,
                        recordingEnabled = recordingEnabled,
                        quickCaptureRecordId = quickCaptureRecordId,
                    )
                }
            }
        }
    }

    private fun awaitTag(tag: String) {
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private suspend fun seedPendingRecord(
        startedAt: Long = System.currentTimeMillis() - 120_000L,
        drinkName: String = "Latte",
    ): GrindRecord {
        val drink = repo.addDrink(drinkName)
        val bean = repo.addBean("Yirgacheffe")
        val profile = repo.addProfile("P1", drink.id, beanIds = listOf(bean.id))
        return repo.insertRecord(
            GrindRecord(
                origin = RecordOrigin.appSession,
                startedAt = startedAt,
                endedAt = startedAt + 25_000L,
                configId = profile.id,
                configName = profile.name,
                drinkName = drink.name,
                beanIds = listOf(bean.id),
                beanNames = listOf(bean.name),
                grind = profile.grind,
                motor = profile.motor,
                feed = profile.feed,
            ),
        )
    }

    @Test
    fun allVersusPendingFilterCountsAndEmptyPrompt() {
        val pending = runBlocking { seedPendingRecord(startedAt = 2_000L) }
        val annotated = runBlocking {
            repo.insertRecord(
                GrindRecord(
                    origin = RecordOrigin.manualReconciliation,
                    startedAt = 1_000L,
                    endedAt = 31_000L,
                    rating = 5,
                ),
            )
        }

        launchRecords()
        awaitTag("record.card.${pending.id}")
        composeRule.onNodeWithTag("record.card.${pending.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("record.card.${annotated.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("record.card.${pending.id}").assertTextContains(
            context.getString(R.string.record_pending),
            substring = false,
        )
        // Pending badge takes precedence over Current on the same card.
        assertEquals(
            0,
            composeRule.onAllNodesWithTag("record.current.badge.${pending.id}", useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )

        composeRule.onNodeWithTag("records.filter.pending").performClick()
        composeRule.onNodeWithTag("record.card.${pending.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("record.card.${annotated.id}").assertDoesNotExist()
        composeRule.onNodeWithTag("records.empty").assertDoesNotExist()

        runBlocking { repo.saveRecordAnnotations(pending.id, rating = 4, liquidWeight = 36.0, brewTime = 28.0, notes = "Sweet") }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("record.card.${pending.id}").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText(context.getString(R.string.records_no_pending_title)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.records_no_pending)).assertIsDisplayed()

        composeRule.onNodeWithTag("records.filter.all").performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onNodeWithTag("record.card.${pending.id}")
                .assertTextContains(context.getString(R.string.record_current), substring = false)
            true
        }
    }

    @Test
    fun detailShowsSnapshotsWithoutPendingBadgeAndAnnotationClearsPending() {
        val record = runBlocking {
            val base = seedPendingRecord()
            repo.deleteDrink(base.configId!!.let { runBlocking { repo.getProfile(it)!!.drinkId!! } })
            base
        }

        launchRecords()
        awaitTag("record.card.${record.id}")
        composeRule.onNodeWithTag("record.card.${record.id}").performClick()
        composeRule.onNodeWithTag("screen.record.detail").assertIsDisplayed()
        composeRule.onNodeWithTag("record.detail.drinkName").assertIsDisplayed()
        composeRule.onNodeWithText("Latte").assertIsDisplayed()
        composeRule.onNodeWithText("Yirgacheffe").assertIsDisplayed()
        composeRule.onNodeWithText("P1").assertIsDisplayed()
        // Android decision #4: no pending badge in record detail.
        composeRule.onNodeWithText(context.getString(R.string.record_pending)).assertDoesNotExist()

        composeRule.onNodeWithTag("record.liquidWeight").performScrollTo().performTextInput("36")
        composeRule.onNodeWithTag("record.liquidWeight").assertIsFocused()
        composeRule.onNodeWithTag("record.liquidWeight").performImeAction()
        composeRule.onNodeWithTag("record.liquidWeight")
            .assertIsNotFocused()
            .assertTextEquals("36")
        assertEquals(null, runBlocking { repo.getRecord(record.id)?.liquidWeight })

        composeRule.onNodeWithTag("record.brewTime").performScrollTo().performTextInput("28")
        composeRule.onNodeWithContentDescription("${context.getString(R.string.record_rating)} 4 / 5")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("record.notes")
            .performScrollTo()
            .performTextInput("  Balanced\nSweet  ")
        composeRule.onNodeWithTag("record.notes")
            .assertIsFocused()
            .assertTextEquals("  Balanced\nSweet  ")
        composeRule.onNodeWithTag("record.notes.keyboardAccessory").assertIsDisplayed()
        composeRule.onNodeWithTag("record.notes.done").performClick()
        composeRule.onNodeWithTag("record.notes")
            .assertIsNotFocused()
            .assertTextEquals("  Balanced\nSweet  ")
        composeRule.onNodeWithTag("record.notes.keyboardAccessory").assertDoesNotExist()
        assertEquals(null, runBlocking { repo.getRecord(record.id)?.notes })

        composeRule.onNodeWithTag("record.detail.save").performScrollTo().performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.getRecord(record.id)?.pending == false }
        }
        val updated = runBlocking { repo.getRecord(record.id) }
        assertEquals(36.0, updated?.liquidWeight)
        assertEquals(28.0, updated?.brewTime)
        assertEquals(4, updated?.rating)
        assertEquals("  Balanced\nSweet  ", updated?.notes)
        assertTrue(updated?.isAnnotated() == true)
    }

    @Test
    fun quickCaptureSavesFieldDataAndKeepsPending() {
        val record = runBlocking { seedPendingRecord() }

        launchRecords(quickCaptureRecordId = record.id)
        awaitTag("quickCapture.autosave")
        composeRule.onNodeWithTag("quickCapture.autosave").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.capture_autosave, 10)).assertIsDisplayed()

        composeRule.onNodeWithTag("quickCapture.beanWeight").performTextInput("18.5")
        composeRule.onNodeWithTag("quickCapture.groundWeight").performTextInput("18.0")
        composeRule.onNodeWithTag("quickCapture.temperature").performTextInput("93")
        composeRule.onNodeWithTag("quickCapture.humidity").performTextInput("55")
        composeRule.onNodeWithText(context.getString(R.string.capture_autosave, 10)).assertIsDisplayed()
        composeRule.onNodeWithTag("quickCapture.save").performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.getRecord(record.id)?.beanWeight == 18.5 }
        }
        val saved = runBlocking { repo.getRecord(record.id) }
        assertNotNull(saved)
        assertEquals(18.0, saved?.groundWeight)
        assertEquals(93.0, saved?.temperature)
        assertEquals(55.0, saved?.humidity)
        assertTrue(saved?.pending == true)
    }

    @Test
    fun quickCaptureWaitsForRequestedRecordEmissionAndClosesOnlyAfterActualDeletion() {
        val requestedId = mutableStateOf<java.util.UUID?>(null)
        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    RecordsTab(
                        repository = repo,
                        quickCaptureRecordId = requestedId.value,
                    )
                }
            }
        }
        awaitTag("records.empty")

        val record = GrindRecord(
            origin = RecordOrigin.appSession,
            startedAt = 1_000L,
            endedAt = 2_000L,
            drinkName = "Latte",
            configName = "Delayed emission",
        )
        composeRule.runOnIdle { requestedId.value = record.id }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quickCapture.header").assertDoesNotExist()

        // The request is already visible while Room still holds the older empty-list snapshot.
        runBlocking { repo.insertRecord(record) }
        awaitTag("quickCapture.header")
        composeRule.onNodeWithTag("quickCapture.header").assertIsDisplayed()
        composeRule.onNodeWithTag("screen.record.detail").assertIsDisplayed()

        runBlocking { repo.deleteRecord(record.id) }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("quickCapture.header").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("screen.record.detail").assertDoesNotExist()
        composeRule.onNodeWithTag("records.empty").assertIsDisplayed()
    }

    @Test
    fun reconcileDisablesMultiStepProfileAndSavesEditedSingleStep() {
        val drink = runBlocking { repo.addDrink("Espresso") }
        val single = runBlocking {
            repo.addProfile(
                "Single",
                drink.id,
                stepPlan = GrindStepPlan.of(GrindStep(grind = 900, motor = 1100, feed = 80)),
            )
        }
        runBlocking {
            repo.addProfile(
                "Double",
                drink.id,
                stepPlan = GrindStepPlan.of(
                    listOf(
                        GrindStep(grind = 800, motor = 1000, feed = 70),
                        GrindStep(grind = 1000, motor = 1200, feed = 90),
                    ),
                ),
            )
        }

        launchRecords()
        awaitTag("records.add")
        composeRule.onNodeWithTag("records.add").performClick()
        composeRule.onNodeWithTag("record.reconcile.save").performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag("record.drink.picker").performClick()
        composeRule.onNodeWithTag("record.drink.option.${drink.id}").performClick()
        composeRule.onNodeWithTag("record.multiStepManualHint").assertIsDisplayed()

        composeRule.onNodeWithTag("record.config.picker").performClick()
        composeRule.onNodeWithTag("record.config.option.${single.id}").assertIsEnabled().performClick()

        composeRule.onNodeWithTag("record.param.grind.value").performClick()
        composeRule.onNodeWithTag("record.param.input").performTextClearance()
        composeRule.onNodeWithTag("record.param.input").performTextInput("920")
        composeRule.onNodeWithTag("record.param.input").assertIsFocused()
        composeRule.onNodeWithTag("record.param.input").performImeAction()
        composeRule.onNodeWithTag("record.param.input")
            .assertIsNotFocused()
            .assertEditableTextEquals("920")
        composeRule.onNodeWithTag("record.param.input.confirm").assertIsDisplayed()
        composeRule.onNodeWithTag("record.param.input.confirm").performClick()
        composeRule.onNodeWithTag("record.param.motor.plus").performClick()
        composeRule.onNodeWithTag("record.param.feed.minus").performClick()

        composeRule.onNodeWithTag("record.reconcile.save").performScrollTo().assertIsEnabled().performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.records.first().size == 1 }
        }
        val created = runBlocking { repo.records.first().single() }
        assertEquals(RecordOrigin.manualReconciliation, created.origin)
        assertEquals(drink.name, created.drinkName)
        assertEquals("Single", created.configName)
        assertEquals(920, created.grind)
        assertEquals(1101, created.motor)
        assertEquals(79, created.feed)
        assertTrue(created.pending)
    }

    @Test
    fun reconcileRequiresDrinkAndProfileSelection() {
        val drink = runBlocking { repo.addDrink("Americano") }
        val single = runBlocking { repo.addProfile("Single", drink.id) }

        launchRecords()
        awaitTag("records.add")
        composeRule.onNodeWithTag("records.add").performClick()
        composeRule.onNodeWithTag("record.drink.picker").performClick()
        composeRule.onNodeWithTag("record.drink.option.${drink.id}").performClick()
        composeRule.onNodeWithTag("record.config.picker").performClick()
        composeRule.onNodeWithTag("record.config.option.${single.id}").performClick()

        // Clearing the drink resets the selected profile and keeps Save disabled.
        composeRule.onNodeWithTag("record.drink.picker").performClick()
        composeRule.onNodeWithText(context.getString(R.string.record_select)).performClick()
        composeRule.onNodeWithTag("record.reconcile.save").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun multiStepSnapshotsRenderInDetail() {
        val start = System.currentTimeMillis() - 300_000L
        val record = runBlocking {
            repo.insertRecord(
                GrindRecord(
                    origin = RecordOrigin.physicalSession,
                    startedAt = start,
                    endedAt = start + 50_000L,
                    runStatus = RunStatus.incomplete,
                    plannedStepCount = 3,
                    stepSnapshots = listOf(
                        RunStepSnapshot(
                            step = GrindStep(grind = 800, motor = 1100, feed = 75, doseGrams = 18.0),
                            startedAt = start,
                            endedAt = start + 20_000L,
                            origin = SessionOrigin.physicalButton,
                            manuallyStopped = false,
                        ),
                        RunStepSnapshot(
                            step = GrindStep(grind = 950, motor = 1200, feed = 85),
                            startedAt = start + 25_000L,
                            endedAt = start + 50_000L,
                            origin = SessionOrigin.appInitiated,
                            manuallyStopped = true,
                        ),
                    ),
                    drinkName = "Pour Over",
                    configName = "3-Step",
                    grind = 800,
                    motor = 1100,
                    feed = 75,
                ),
            )
        }

        launchRecords()
        awaitTag("record.card.${record.id}")
        composeRule.onNodeWithTag("record.card.${record.id}").assertTextContains(
            context.getString(R.string.record_executed_steps, 2, 3),
            substring = false,
        )
        composeRule.onNodeWithTag("record.card.${record.id}").performClick()

        composeRule.onNodeWithTag("record.detail.incomplete").assertIsDisplayed()
        composeRule.onNodeWithTag("record.detail.stepProgress").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.record_executed_steps, 2, 3)).assertIsDisplayed()
        composeRule.onNodeWithTag("record.step.1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("record.step.2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("record.step.1.dose.value").assertIsDisplayed()
        composeRule.onNodeWithText("18 g").assertIsDisplayed()
    }

    @Test
    fun recordingDisabledHidesAddAndEmptyPromptButKeepsExistingRecordsEditable() {
        launchRecords(recordingEnabled = false)
        composeRule.onNodeWithTag("records.add").assertDoesNotExist()
        composeRule.onNodeWithTag("records.disabled.notice").assertIsDisplayed()
        composeRule.onNodeWithTag("records.empty").assertDoesNotExist()

        val record = runBlocking { seedPendingRecord() }
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("record.card.${record.id}").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("record.card.${record.id}").performClick()
        composeRule.onNodeWithTag("screen.record.detail").assertIsDisplayed()
        composeRule.onNodeWithTag("record.notes").performScrollTo().performTextInput("Kept editable")
        composeRule.onNodeWithTag("record.detail.save").performScrollTo().performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.getRecord(record.id)?.pending == false }
        }
        assertEquals("Kept editable", runBlocking { repo.getRecord(record.id)?.notes })
        assertFalse(runBlocking { repo.getRecord(record.id)?.pending == true })
    }

    @Test
    fun modalReconcileKeepsListBottomNavigationVisible() {
        val events = mutableListOf<Boolean>()

        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    RecordsTab(
                        repository = repo,
                        onBottomNavVisibilityChange = { events.add(it) },
                    )
                }
            }
        }

        composeRule.waitUntil(10_000) { events.isNotEmpty() }
        assertEquals(listOf(false), events)
        awaitTag("records.add")
        composeRule.onNodeWithTag("records.add").performClick()
        composeRule.onNodeWithText(context.getString(R.string.record_reconcile_new)).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(false), events) }

        // Close the modal through the focused window without Espresso's root-focus lookup.
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("input keyevent 4").close()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(context.getString(R.string.record_reconcile_new))
                .fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun quickCaptureHostDetailHidesBottomNavigationUntilBack() {
        val record = runBlocking { seedPendingRecord() }
        val events = mutableListOf<Boolean>()
        val quickCaptureId = mutableStateOf<java.util.UUID?>(record.id)

        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    RecordsTab(
                        repository = repo,
                        quickCaptureRecordId = quickCaptureId.value,
                        onBottomNavVisibilityChange = { events.add(it) },
                    )
                }
            }
        }

        // Quick capture opens its record detail behind the modal sheet, as on iOS.
        awaitTag("quickCapture.autosave")
        composeRule.waitUntil(10_000) { events.lastOrNull() == true }
        composeRule.onNodeWithTag("quickCapture.skip").performClick()
        composeRule.onNodeWithTag("screen.record.detail").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(events.lastOrNull() == true) }

        composeRule.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
        composeRule.onNodeWithTag("records.add").assertIsDisplayed()
        composeRule.waitUntil(10_000) { events.lastOrNull() == false }
        assertFalse(events.lastOrNull() == true)
    }
}
