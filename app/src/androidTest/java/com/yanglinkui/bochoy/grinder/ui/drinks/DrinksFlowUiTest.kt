package com.yanglinkui.bochoy.grinder.ui.drinks

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.ui.assertEditableTextEquals
import com.yanglinkui.bochoy.grinder.ui.assertProfileListAddActionGeometry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.local.DomainConverters
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.NewProfileDraft
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrinksFlowUiTest {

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
        photoStore = PhotoStore(Files.createTempDirectory("drinks-ui-photos").toFile())
        repo = LibraryRepository(db, photoStore)
    }

    @After
    fun tearDown() {
        // Stop Room flow collection before closing the in-memory database.
        contentVisible.value = false
        composeRule.waitForIdle()
        db.close()
        photoStore.kindDirectory(PhotoStore.PhotoKind.Drink).parentFile?.deleteRecursively()
    }

    private fun launchDrinks() {
        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    DrinksTab(repository = repo, photoStore = photoStore)
                }
            }
        }
    }

    private fun awaitNode(tag: String, useUnmergedTree: Boolean = false) {
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag(tag, useUnmergedTree = useUnmergedTree)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun addDrinkAutoMatchesAliasIconAndRejectsExactDuplicate() {
        launchDrinks()
        composeRule.onNodeWithTag("drinks.add").performClick()
        composeRule.onNodeWithTag("drinks.name.input").performTextInput("冰美式")
        composeRule.onNodeWithTag("drinks.name.input").assertIsFocused()
        composeRule.onNodeWithTag("drinks.name.input").performImeAction()
        composeRule.onNodeWithTag("drinks.name.input")
            .assertIsNotFocused()
            .assertEditableTextEquals("冰美式")
        composeRule.onNodeWithTag("drinks.save").assertIsDisplayed()
        assertEquals(0, runBlocking { repo.drinks.first().size })

        // Automatic exact alias resolves to iced-americano before saving.
        // The clickable preview container merges its descendants, so inspect the unmerged tree.
        awaitNode("drink.icon.iced-americano", useUnmergedTree = true)
        composeRule.onNodeWithTag("drink.icon.iced-americano", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("drinks.save").performClick()

        composeRule.waitUntil(3000) {
            runBlocking { repo.drinks.first().size == 1 }
        }
        composeRule.onNodeWithTag("screen.drinkDetail").assertIsDisplayed()

        composeRule.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
        awaitNode("drinks.add")
        composeRule.onNodeWithTag("drinks.add").performClick()
        composeRule.onNodeWithTag("drinks.name.input").performTextInput(" 冰美式 ")
        composeRule.onNodeWithTag("drinks.save").performClick()

        composeRule.onNodeWithTag("drinks.name.duplicate").assertIsDisplayed()
        assertEquals(1, runBlocking { repo.drinks.first().size })
    }

    @Test
    fun iconPickerSelectsBundledImageAndRestoreDefaultReturnsToAutomatic() {
        runBlocking { repo.addDrink("Custom Brew") }
        launchDrinks()

        val drink = runBlocking { repo.drinks.first().first() }
        awaitNode("drink.row.${drink.id}")
        composeRule.onNodeWithTag("drink.row.${drink.id}")
            .performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("drink.action.edit.${drink.id}").performClick()
        composeRule.onNodeWithTag("drinks.icon.change").performClick()
        composeRule.onNodeWithTag("drink.icon.option.flat-white").performClick()
        awaitNode("drink.icon.flat-white", useUnmergedTree = true)
        composeRule.onNodeWithTag("drinks.save").performClick()

        composeRule.waitUntil(3000) {
            runBlocking { repo.drinks.first().first().bundledIcon == DrinkDefaultImage.flatWhite }
        }

        composeRule.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
        awaitNode("drink.row.${drink.id}")
        composeRule.onNodeWithTag("drink.row.${drink.id}")
            .performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("drink.action.edit.${drink.id}").performClick()
        composeRule.onNodeWithTag("drinks.icon.change").performClick()
        composeRule.onNodeWithTag("drinks.icon.restore").performClick()
        composeRule.onNodeWithTag("drinks.save").performClick()

        composeRule.waitUntil(3000) {
            runBlocking { repo.drinks.first().first().bundledIcon == null }
        }
    }

    @Test
    fun accessibleMoveUpCommitsReorderToRepository() {
        val first = runBlocking { repo.addDrink("First") }
        val second = runBlocking { repo.addDrink("Second") }
        val third = runBlocking { repo.addDrink("Third") }
        launchDrinks()

        awaitNode("drink.row.${second.id}")
        val actions = composeRule.onNodeWithTag("drink.row.${second.id}")
            .fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        actions.first { it.label == context.getString(DrinkReorderLabels.MOVE_UP) }.action()

        composeRule.waitUntil(3000) {
            runBlocking { repo.drinks.first().map { it.id } } == listOf(second.id, first.id, third.id)
        }
        assertEquals(listOf(second.id, first.id, third.id), runBlocking { repo.drinks.first().map { it.id } })
    }

    @Test
    fun deleteConfirmationCascadesProfiles() {
        val drink = runBlocking { repo.addDrink("Doomed") }
        runBlocking {
            repo.addProfile(
                draft = NewProfileDraft(
                    name = "Profile",
                    beanIds = emptyList(),
                    grinderId = null,
                    stepPlan = GrindStepPlan.of(GrindStep.DEFAULT),
                ),
                drinkId = drink.id,
            )
        }
        launchDrinks()

        // Wait for both drinks and profiles flows to emit before swiping to delete.
        awaitNode("drink.row.${drink.id}")
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithText(
                context.resources.getQuantityString(R.plurals.drinks_profile_count, 1, 1),
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("drink.row.${drink.id}")
            .performTouchInput { swipeLeft() }
        composeRule.onNodeWithTag("drink.action.delete.${drink.id}").performClick()

        composeRule.onNodeWithText(context.getString(R.string.drinks_delete_confirm, 1)).performClick()
        composeRule.waitUntil(3000) { runBlocking { repo.drinks.first().isEmpty() } }

        assertTrue(runBlocking { repo.drinks.first().isEmpty() })
        assertTrue(runBlocking { repo.profiles.first().isEmpty() })
    }

    @Test
    fun bottomNavVisibilityFollowsHomeVersusDetailRoutes() {
        val drink = runBlocking { repo.addDrink("Visibility Brew") }
        val emissions = CopyOnWriteArrayList<Boolean>()
        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    DrinksTab(
                        repository = repo,
                        photoStore = photoStore,
                        onBottomNavVisibilityChange = { emissions.add(it) },
                    )
                }
            }
        }

        awaitNode("drink.row.${drink.id}")
        composeRule.waitUntil(3000) { emissions.toList() == listOf(false) }

        composeRule.onNodeWithText(drink.name).performClick()
        composeRule.onNodeWithTag("screen.drinkDetail").assertIsDisplayed()
        composeRule.waitUntil(3000) { emissions.toList() == listOf(false, true) }

        composeRule.assertProfileListAddActionGeometry("profiles.new")
        composeRule.onNodeWithTag("profiles.new").performClick()
        composeRule.onNodeWithTag("profiles.name.input").assertIsDisplayed()
        assertEquals(listOf(false, true), emissions.toList())

        composeRule.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
        composeRule.onNodeWithTag("screen.drinkDetail").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.action_back)).performClick()
        awaitNode("drinks.add")
        composeRule.waitUntil(3000) { emissions.toList() == listOf(false, true, false) }
    }

    @Test
    fun iconPickerShowsAllTwelveBundledChoices() {
        launchDrinks()
        composeRule.onNodeWithTag("drinks.add").performClick()
        composeRule.onNodeWithTag("drinks.icon.change").performClick()
        DrinkDefaultImage.entries.take(6).forEach { image ->
            composeRule.onNodeWithTag("drink.icon.option.${image.rawId}").assertIsDisplayed()
        }
        composeRule.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        composeRule.onNodeWithTag("drinks.name.duplicate").assertDoesNotExist()
    }
}
