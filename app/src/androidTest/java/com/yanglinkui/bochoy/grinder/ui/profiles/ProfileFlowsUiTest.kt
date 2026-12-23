package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.local.DomainConverters
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.domain.NewProfileDraft
import com.yanglinkui.bochoy.grinder.ui.drinks.DrinksTab
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileFlowsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var db: BochoyDatabase
    private lateinit var photoStore: PhotoStore
    private lateinit var repo: LibraryRepository
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, BochoyDatabase::class.java)
            .addTypeConverter(DomainConverters())
            .build()
        photoStore = PhotoStore(Files.createTempDirectory("profile-ui-photos").toFile())
        repo = LibraryRepository(db, photoStore)
    }

    @After
    fun tearDown() {
        db.close()
        photoStore.kindDirectory(PhotoStore.PhotoKind.Drink).parentFile?.deleteRecursively()
    }

    @Test
    fun wizardWithNoBeansAndSingleGrinderGoesStraightFromNameToParameters() {
        val drink = runBlocking { repo.addDrink("Espresso") }
        runBlocking {
            repo.addGrinder(name = "CRYSTAL", transportAddress = "02:00:00:00:00:01")
        }
        launchDrinks()

        openWizard(drink)
        composeRule.onNodeWithTag("profiles.beans.continue").assertDoesNotExist()
        composeRule.onNodeWithTag("profiles.grinder.use").assertDoesNotExist()

        composeRule.onNodeWithTag("profiles.name.input").performTextInput("Single Shot")
        composeRule.onNodeWithTag("profiles.name.continue").performClick()

        // Defaults: grind 830, motor 1200, feed 88, dose 18 g.
        composeRule.onNodeWithTag("parameter.grind.value").assertTextEquals("830")
        composeRule.onNodeWithTag("parameter.motor.value").assertTextEquals("1200")
        composeRule.onNodeWithTag("parameter.feed.value").assertTextEquals("88")
        composeRule.onNodeWithTag("parameter.dose.value").assertTextEquals("18")

        composeRule.onNodeWithTag("profiles.save").performClick()
        composeRule.waitUntil(3000) { runBlocking { repo.profiles.first().size == 1 } }
        val saved = runBlocking { repo.profiles.first().first() }
        assertEquals("Single Shot", saved.name)
        assertEquals(GrindStep(830, 1200, 88, 18.0), saved.firstStep)
        assertEquals(runBlocking { repo.grinders.first().single().id }, saved.grinderId)
    }

    @Test
    fun wizardDynamicStepsMultiSelectBeansDefaultGrinderAndBlankDose() {
        val drink = runBlocking { repo.addDrink("Latte") }
        val activeBean = runBlocking { repo.addBean(name = "Ethiopia", color = "#4a6fa5") }
        val finishedBean = runBlocking {
            val bean = repo.addBean(name = "Old Sumatra", color = "#a6533f")
            repo.toggleFinished(bean.id)
        }
        runBlocking {
            repo.addGrinder(name = "Grinder A", transportAddress = "02:00:00:00:00:0A")
            repo.addGrinder(name = "Grinder B", transportAddress = "02:00:00:00:00:0B")
        }
        launchDrinks()

        openWizard(drink)
        composeRule.onNodeWithTag("profiles.name.input").performTextInput("Two Step")
        composeRule.onNodeWithTag("profiles.name.continue").performClick()

        // Beans step: finished bean hidden until toggle.
        composeRule.onNodeWithTag("profiles.bean.option.${finishedBean.id}").assertDoesNotExist()
        composeRule.onNodeWithTag("profiles.showFinished").performClick()
        composeRule.onNodeWithTag("profiles.bean.option.${finishedBean.id}").performClick()
        composeRule.onNodeWithTag("profiles.bean.option.${activeBean.id}").performClick()
        composeRule.onNodeWithTag("profiles.beans.continue").performClick()

        // The default grinder is captured without a separate wizard step.
        val grinders = runBlocking { repo.grinders.first() }
        composeRule.onNodeWithTag("profiles.grinder.use").assertDoesNotExist()

        // Parameters: add second step, clear dose on first step, cap at 5 steps.
        composeRule.onNodeWithTag("parameter.step.add").performScrollTo().performClick()
        composeRule.onNodeWithTag("parameter.step.2.grind.value").assertIsDisplayed()
        composeRule.onNodeWithTag("parameter.dose.value").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("parameter.step.add").performScrollTo().performClick()
        composeRule.onNodeWithTag("parameter.step.add").performScrollTo().performClick()
        composeRule.onNodeWithTag("parameter.step.add").performScrollTo().performClick()
        composeRule.onNodeWithTag("parameter.step.add").assertIsNotEnabled()
        composeRule.onNodeWithTag("parameter.step.2.delete").performScrollTo().performClick()

        composeRule.onNodeWithTag("profiles.save").performScrollTo().performClick()
        composeRule.waitUntil(3000) { runBlocking { repo.profiles.first().isNotEmpty() } }

        val saved = runBlocking { repo.profiles.first().first() }
        assertEquals(listOf(finishedBean.id, activeBean.id), saved.beanIds)
        assertEquals(grinders.first().id, saved.grinderId)
        assertEquals(4, saved.steps.size)
        assertNull(saved.steps[0].doseGrams)
        assertNotNull(saved.steps[1].doseGrams)
    }

    @Test
    fun ordinaryEntrySendsUnsavedDraftAndHeaderSavePersists() {
        val drink = runBlocking { repo.addDrink("Americano") }
        val grinder = runBlocking {
            repo.addGrinder(name = "CRYSTAL", transportAddress = "02:00:00:00:00:01")
        }
        val profile = runBlocking {
            repo.addProfile(
                NewProfileDraft(
                    "Americano",
                    emptyList(),
                    grinder.id,
                    GrindStepPlan.of(GrindStep.DEFAULT),
                ),
                drink.id,
            )
        }
        var prepared: GrindStepPlan? = null
        var sessionState by mutableStateOf(ProfileSessionUiState())
        launchDrinks(
            sessionProvider = { sessionState },
            callbacks = ProfileSessionCallbacks(
                onPrepare = { plan ->
                    prepared = plan
                    sessionState = sessionState.copy(
                        phase = ReadyPhase.ReadyToStart,
                        systemState = ReadySystemState.Idle,
                        hasVerifiedParameters = true,
                        pushedParameters = plan.parameters,
                        currentPreparedStep = ReadyStepUi(plan.firstStep),
                    )
                },
                onCancelPreparation = {
                    sessionState = sessionState.copy(
                        phase = ReadyPhase.Idle,
                        hasVerifiedParameters = false,
                        pushedParameters = null,
                        currentPreparedStep = null,
                    )
                },
            ),
        )

        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        awaitNode("profile.card.${profile.id}")
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()

        composeRule.onNodeWithTag("parameter.save.header").assertIsDisplayed()
        composeRule.onNodeWithTag("parameter.send").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("parameter.step.add").assertDoesNotExist()

        composeRule.onNodeWithTag("parameter.grind.value").performTextClearance()
        composeRule.onNodeWithTag("parameter.grind.value").performTextInput("950")
        composeRule.onNodeWithTag("parameter.grind.value").performImeAction()
        composeRule.onNodeWithTag("parameter.send").performScrollTo().performClick()

        assertEquals(950, prepared?.firstStep?.grind)
        assertEquals(830, runBlocking { repo.profiles.first().first().grind })
        composeRule.onNodeWithTag("screen.ready").assertIsDisplayed()

        // Cancel preparation from Ready returns to drink detail (iOS onCancelReady -> selectedProfile = nil)
        // without persisting the unsaved 950 draft.
        composeRule.onAllNodesWithContentDescription(context.getString(R.string.action_back))
            .filterToOne(hasAnyAncestor(hasTestTag("screen.ready")))
            .performClick()
        composeRule.onNodeWithTag("screen.drinkDetail").assertIsDisplayed()
        assertEquals(830, runBlocking { repo.profiles.first().first().grind })

        // Re-open and persist an edited draft via the header Save button.
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()
        composeRule.onNodeWithTag("parameter.grind.value").performTextClearance()
        composeRule.onNodeWithTag("parameter.grind.value").performTextInput("950")
        composeRule.onNodeWithTag("parameter.grind.value").performImeAction()
        composeRule.onNodeWithTag("parameter.save.header").performClick()
        composeRule.waitUntil(3000) { runBlocking { repo.profiles.first().first().grind == 950 } }
    }

    @Test
    fun structuralEntryHasBottomSaveOnlyAndSavesStepStructure() {
        val drink = runBlocking { repo.addDrink("Filter") }
        val profile = runBlocking {
            repo.addProfile(
                NewProfileDraft("Filter", emptyList(), null, GrindStepPlan.of(GrindStep.DEFAULT)),
                drink.id,
            )
        }
        launchDrinks()

        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        awaitNode("profile.card.${profile.id}")
        composeRule.onNodeWithTag("profile.card.${profile.id}").performTouchInput {
            swipeLeft()
        }
        composeRule.onNodeWithTag("profile.action.edit.${profile.id}").performClick()

        composeRule.onNodeWithTag("parameter.save.header").assertDoesNotExist()
        composeRule.onNodeWithTag("parameter.send").assertDoesNotExist()
        composeRule.onNodeWithTag("parameter.step.add").performScrollTo().performClick()
        composeRule.onNodeWithTag("parameter.save").performScrollTo().performClick()

        composeRule.waitUntil(3000) { runBlocking { repo.profiles.first().first().steps.size == 2 } }
        assertEquals(2, runBlocking { repo.profiles.first().first().steps.size })
    }

    @Test
    fun unassignedProfileCannotStartPreparation() {
        val drink = runBlocking { repo.addDrink("Filter") }
        val profile = runBlocking {
            repo.addProfile(
                NewProfileDraft("Unassigned", emptyList(), null, GrindStepPlan.of(GrindStep.DEFAULT)),
                drink.id,
            )
        }
        var prepareCalls = 0
        launchDrinks(
            callbacks = ProfileSessionCallbacks(onPrepare = { prepareCalls++ }),
        )

        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        awaitNode("profile.card.${profile.id}")
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()

        composeRule.onNodeWithTag("parameter.send").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.params_grinder_required)).assertIsDisplayed()
        composeRule.onNodeWithTag("screen.ready").assertDoesNotExist()
        assertEquals(0, prepareCalls)
    }

    @Test
    fun structuralEntryClearsGrinderAssociationAndPersistsIt() {
        val drink = runBlocking { repo.addDrink("Espresso") }
        val grinder = runBlocking {
            repo.addGrinder(name = "CRYSTAL", transportAddress = "02:00:00:00:00:01")
        }
        val profile = runBlocking {
            repo.addProfile(
                NewProfileDraft(
                    "Linked",
                    emptyList(),
                    grinder.id,
                    GrindStepPlan.of(GrindStep.DEFAULT),
                ),
                drink.id,
            )
        }
        launchDrinks()

        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        awaitNode("profile.card.${profile.id}")
        composeRule.onNodeWithTag("profile.card.${profile.id}").performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("profile.action.edit.${profile.id}").performClick()

        composeRule.onNodeWithTag("parameter.grinder.picker").performScrollTo().performClick()
        composeRule.onNodeWithTag("parameter.grinder.option.unassigned").performClick()
        composeRule.onNodeWithTag("parameter.grinder.picker")
            .assertTextEquals(context.getString(R.string.params_grinder_unassigned))
        composeRule.onNodeWithTag("parameter.save").performScrollTo().performClick()

        composeRule.waitUntil(3000) {
            runBlocking { repo.profiles.first().first().grinderId == null }
        }
        assertNull(runBlocking { repo.profiles.first().first().grinderId })
    }

    @Test
    fun beanLinksSheetLinksContinuouslyAndUnlinksWithConfirmation() {
        val drink = runBlocking { repo.addDrink("Mocha") }
        val profile = runBlocking {
            repo.addProfile(
                NewProfileDraft("Mocha", emptyList(), null, GrindStepPlan.of(GrindStep.DEFAULT)),
                drink.id,
            )
        }
        val beanA = runBlocking { repo.addBean(name = "Bean A", color = "#4a6fa5") }
        val beanB = runBlocking { repo.addBean(name = "Bean B", color = "#a6533f") }
        launchDrinks()

        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        awaitNode("profile.card.${profile.id}")
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()
        composeRule.onNodeWithTag("profile.linkedBeans").performScrollTo().performClick()

        composeRule.onNodeWithTag("profiles.addBean").performClick()
        composeRule.onNodeWithTag("profiles.beanPicker.${beanA.id}").performClick()
        composeRule.onNodeWithTag("profiles.beanPicker.${beanB.id}").performClick()
        composeRule.onNodeWithTag("profiles.beanPicker.done").performClick()

        composeRule.waitUntil(3000) {
            runBlocking { repo.profiles.first().first().beanIds.size == 2 }
        }
        assertEquals(listOf(beanA.id, beanB.id), runBlocking { repo.profiles.first().first().beanIds })

        composeRule.onNodeWithTag("profile.bean.unlink.${beanA.id}").performClick()
        composeRule.onNode(
            hasText(context.getString(R.string.action_unlink)) and hasClickAction(),
        ).performClick()
        composeRule.waitUntil(3000) {
            runBlocking { repo.profiles.first().first().beanIds == listOf(beanB.id) }
        }
    }

    @Test
    fun routeAndUnsavedProfileDraftSurviveSaveableStateHolderTabSwitch() {
        val drink = runBlocking { repo.addDrink("Tab Switch") }
        val profile = runBlocking {
            repo.addProfile(
                NewProfileDraft("Americano", emptyList(), null, GrindStepPlan.of(GrindStep.DEFAULT)),
                drink.id,
            )
        }
        var showDrinks by mutableStateOf(true)
        composeRule.setContent {
            BochoyGrinderTheme {
                val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                if (showDrinks) {
                    holder.SaveableStateProvider("drinks") {
                        DrinksTab(repository = repo, photoStore = photoStore)
                    }
                } else {
                    androidx.compose.material3.Text("Other tab")
                }
            }
        }

        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        awaitNode("profile.card.${profile.id}")
        composeRule.onNodeWithTag("profile.card.${profile.id}").performClick()
        composeRule.onNodeWithTag("parameter.grind.value").performTextClearance()
        composeRule.onNodeWithTag("parameter.grind.value").performTextInput("950")
        composeRule.onNodeWithTag("parameter.grind.value").performImeAction()

        composeRule.runOnUiThread { showDrinks = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen.profileDetail").assertDoesNotExist()

        composeRule.runOnUiThread { showDrinks = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("screen.profileDetail").assertIsDisplayed()
        composeRule.onNodeWithTag("parameter.grind.value").assertTextEquals("950")
        assertEquals(830, runBlocking { repo.profiles.first().first().grind })
    }

    private fun awaitNode(tag: String) {
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitText(text: String) {
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun launchDrinks(
        session: ProfileSessionUiState = ProfileSessionUiState.Disconnected,
        sessionProvider: (() -> ProfileSessionUiState)? = null,
        callbacks: ProfileSessionCallbacks = ProfileSessionCallbacks(),
    ) {
        composeRule.setContent {
            BochoyGrinderTheme {
                DrinksTab(
                    repository = repo,
                    photoStore = photoStore,
                    session = sessionProvider?.invoke() ?: session,
                    sessionCallbacks = callbacks,
                )
            }
        }
    }

    private fun openWizard(drink: Drink) {
        awaitText(drink.name)
        composeRule.onNodeWithText(drink.name).performClick()
        composeRule.onNodeWithTag("profiles.new").performClick()
    }
}
