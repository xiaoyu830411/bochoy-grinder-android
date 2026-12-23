package com.yanglinkui.bochoy.grinder.ui.beans

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.ui.assertEditableTextEquals
import com.yanglinkui.bochoy.grinder.ui.assertProfileListAddActionGeometry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.data.LibraryRepository
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.local.DomainConverters
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BeansTabTest {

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
        photoStore = PhotoStore(Files.createTempDirectory("beans-ui-photos").toFile())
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

    private fun launchBeans() {
        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    BeansTab(repository = repo, photoStore = photoStore)
                }
            }
        }
    }

    private fun awaitTag(tag: String) {
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun addBeanRequiresNonBlankNameAndTrimsFields() {
        launchBeans()
        composeRule.onNodeWithTag("beans.add").performClick()

        composeRule.onNodeWithTag("bean.new.name").performTextInput("   ")
        composeRule.onNodeWithTag("bean.new.save").assertIsNotEnabled()

        composeRule.onNodeWithTag("bean.new.name").performTextClearance()
        composeRule.onNodeWithTag("bean.new.name").performTextInput("  耶加雪菲  ")
        composeRule.onNodeWithTag("bean.new.name").assertIsFocused()
        composeRule.onNodeWithTag("bean.new.name").performImeAction()
        composeRule.onNodeWithTag("bean.new.name")
            .assertIsNotFocused()
            .assertEditableTextEquals("  耶加雪菲  ")
        assertTrue(runBlocking { repo.beans.first().isEmpty() })

        composeRule.onNodeWithTag("bean.new.roaster").performTextInput("  烘焙商  ")
        composeRule.onNodeWithTag("bean.new.roaster").assertIsFocused()
        composeRule.onNodeWithTag("bean.new.roaster").performImeAction()
        composeRule.onNodeWithTag("bean.new.roaster")
            .assertIsNotFocused()
            .assertEditableTextEquals("  烘焙商  ")
        assertTrue(runBlocking { repo.beans.first().isEmpty() })
        composeRule.onNodeWithTag("bean.new.save").assertIsEnabled().performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.beans.first().size == 1 }
        }
        val saved = runBlocking { repo.beans.first().single() }
        assertEquals("耶加雪菲", saved.name)
        assertEquals("烘焙商", saved.roaster)
        composeRule.onNodeWithText(context.getString(R.string.toast_bean_saved)).assertIsDisplayed()
        composeRule.onNodeWithTag("bean.card.${saved.id}").assertIsDisplayed()
    }

    @Test
    fun searchMatchesBeanNameAndLinkedDrinkName() {
        val alpha = runBlocking { repo.addBean("Alpha", "Roaster A") }
        val beta = runBlocking { repo.addBean("Beta", "Roaster B") }
        val drink = runBlocking { repo.addDrink("周末手冲") }
        runBlocking { repo.addProfile("V60", drink.id, beanIds = listOf(beta.id)) }

        launchBeans()
        awaitTag("beans.search.toggle")
        composeRule.onNodeWithTag("beans.search.toggle").performClick()
        composeRule.onNodeWithTag("beans.search.input").performTextInput("手冲")

        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("bean.card.${beta.id}").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("bean.card.${alpha.id}").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("beans.search.input").assertIsFocused()
        composeRule.onNodeWithTag("beans.search.input").performImeAction()
        composeRule.onNodeWithTag("beans.search.input")
            .assertIsNotFocused()
            .assertTextEquals("手冲")
        composeRule.onNodeWithTag("beans.search.bar").assertIsDisplayed()

        composeRule.onNodeWithTag("beans.search.input").performTextClearance()
        composeRule.onNodeWithTag("beans.search.input").performTextInput("alpha")
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag("bean.card.${alpha.id}").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("bean.card.${beta.id}").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun detailLinksUnlinksProfileAndSavesBeanRating() {
        val bean = runBlocking { repo.addBean("Mandheling", "Sumatra") }
        val drink = runBlocking { repo.addDrink("Latte") }
        val profile = runBlocking {
            repo.addProfile("Latte Profile", drink.id, stepPlan = GrindStepPlan.of())
        }

        launchBeans()
        awaitTag("bean.card.${bean.id}")
        composeRule.onNodeWithTag("bean.card.${bean.id}").performClick()
        composeRule.onNodeWithTag("screen.bean.detail").assertIsDisplayed()

        composeRule.onNodeWithTag("bean.detail.linkProfile").performScrollTo()
        composeRule.assertProfileListAddActionGeometry("bean.detail.linkProfile")
        composeRule.onNodeWithTag("bean.detail.linkProfile").performClick()
        composeRule.onNodeWithTag("bean.linkPicker.${profile.id}").performClick()
        composeRule.waitUntil(10_000) {
            runBlocking { repo.getProfile(profile.id)?.beanIds?.contains(bean.id) == true }
        }

        composeRule.onNodeWithTag("bean.detail.rate").performClick()
        composeRule.onNodeWithTag("screen.bean.rating").assertIsDisplayed()
        composeRule.onNodeWithTag("bean.rating.save").assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("${context.getString(R.string.beans_overall)} 4 / 5")
            .performClick()
        composeRule.onNodeWithTag("taste.acidity.5").performScrollTo().performClick()
        composeRule.onNodeWithTag("taste.sweetness.4").performScrollTo().performClick()
        composeRule.onNodeWithTag("taste.bitterness.3").performScrollTo().performClick()
        composeRule.onNodeWithTag("taste.astringency.2").performScrollTo().performClick()
        composeRule.onNodeWithTag("bean.rating.save").performScrollTo().performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.getBean(bean.id)?.rating == 4 }
        }
        val rated = runBlocking { repo.getBean(bean.id) }
        assertEquals(4, rated?.rating)
        assertEquals(5, rated?.acidity)
        assertEquals(2, rated?.astringency)

        composeRule.onNodeWithTag("screen.bean.detail").assertIsDisplayed()
        composeRule.onNodeWithTag("bean.profile.unlink.${profile.id}").performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(R.string.action_unlink)).performClick()
        composeRule.waitUntil(10_000) {
            runBlocking { repo.getProfile(profile.id)?.beanIds?.isEmpty() == true }
        }
    }

    @Test
    fun finishedToggleFavoriteAndDeleteConfirmationRemoveBeanAndPhoto() {
        val bean = runBlocking { repo.addBean("Photo Bean", "Roaster") }
        val jpeg = solidJpeg(400, 300)
        val withPhoto = runBlocking { repo.updateBeanPhoto(bean.id, jpeg) }
        val photoFile = photoStore.fileFor(PhotoStore.PhotoKind.Bean, withPhoto.photoPath)
        assertTrue(photoFile?.isFile == true)

        launchBeans()
        awaitTag("bean.card.${bean.id}")
        composeRule.onNodeWithTag("bean.card.${bean.id}").performClick()
        composeRule.onNodeWithTag("screen.bean.detail").assertIsDisplayed()

        composeRule.onNodeWithTag("bean.detail.finish").performClick()
        composeRule.waitUntil(10_000) {
            runBlocking { repo.getBean(bean.id)?.isFinished == true }
        }
        composeRule.onNodeWithText(context.getString(R.string.toast_bean_finished)).assertIsDisplayed()

        composeRule.onNodeWithTag("bean.detail.favorite").performClick()
        composeRule.waitUntil(10_000) {
            runBlocking { repo.getBean(bean.id)?.isFavorite == true }
        }

        composeRule.onNodeWithTag("bean.detail.delete").performScrollTo().performClick()
        composeRule.onNodeWithText(context.getString(R.string.beans_delete_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.action_delete)).onLast().performClick()

        composeRule.waitUntil(10_000) {
            runBlocking { repo.beans.first().isEmpty() } && photoFile?.exists() == false
        }
        assertFalse(photoFile?.exists() == true)
        assertNull(runBlocking { repo.getBean(bean.id) })
    }

    @Test
    fun emptyLibraryShowsBeansEmptyPrompt() {
        launchBeans()
        composeRule.onNodeWithTag("screen.beans").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.beans_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithTag("beans.add").assertIsDisplayed()
        composeRule.onNodeWithTag("bean.new.save").assertDoesNotExist()
    }

    @Test
    fun bottomNavVisibilityHidesOnDetailAndRatingAndRestoresOnBack() {
        val bean = runBlocking { repo.addBean("Visibility Bean") }
        val events = mutableListOf<Boolean>()

        composeRule.setContent {
            if (contentVisible.value) {
                BochoyGrinderTheme {
                    BeansTab(
                        repository = repo,
                        photoStore = photoStore,
                        onBottomNavVisibilityChange = { events.add(it) },
                    )
                }
            }
        }

        composeRule.waitUntil(10_000) { events.isNotEmpty() }
        assertEquals(listOf(false), events)

        awaitTag("bean.card.${bean.id}")
        composeRule.onNodeWithTag("bean.card.${bean.id}").performClick()
        composeRule.onNodeWithTag("screen.bean.detail").assertIsDisplayed()
        composeRule.waitUntil(10_000) { events.lastOrNull() == true }
        assertEquals(listOf(false, true), events)

        composeRule.onNodeWithTag("bean.detail.rate").performClick()
        composeRule.onNodeWithTag("screen.bean.rating").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(false, true), events) }

        Espresso.pressBack()
        composeRule.onNodeWithTag("screen.bean.detail").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(false, true), events) }

        Espresso.pressBack()
        composeRule.onNodeWithTag("beans.add").assertIsDisplayed()
        composeRule.waitUntil(10_000) { events.lastOrNull() == false }
        assertEquals(listOf(false, true, false), events)
    }

    private fun solidJpeg(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF4A6FA5.toInt())
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)
        bitmap.recycle()
        return stream.toByteArray()
    }
}
