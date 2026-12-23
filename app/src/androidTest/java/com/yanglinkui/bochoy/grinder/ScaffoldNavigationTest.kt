package com.yanglinkui.bochoy.grinder

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.ui.MainTab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class ScaffoldNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun resolveOneTimeGates() {
        val application = composeRule.activity.application as BochoyGrinderApp
        runBlocking {
            application.container.preferences.acknowledgeSafetyUse()
            application.container.preferences.setOnboardingResolved()
        }
        composeRule.activityRule.scenario.recreate()
    }

    @Test
    fun allFourTabsCanBeSelected() {
        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        MainTab.entries.forEach { tab ->
            composeRule.onNodeWithTag("tab.${tab.name}")
                .performClick()
                .assertIsSelected()
        }
    }

    @Test
    fun drinkDetailsHideBottomNavigationAndBackRestoresEachLevel() {
        assumeTrue(BuildConfig.DEMO_MODE)
        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        val (drink, profile) = awaitDemoDrinkProfile()

        composeRule.onNodeWithTag("drink.row.content.${drink.id}").performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.drinkDetail"))
        composeRule.onNodeWithTag("tab.Drinks").assertDoesNotExist()

        composeRule.onNodeWithTag("profile.card.${profile.id}").performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.profileDetail"))
        composeRule.onNodeWithTag("tab.Drinks").assertDoesNotExist()

        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.drinkDetail"))
        composeRule.onNodeWithTag("screen.profileDetail").assertDoesNotExist()
        composeRule.onNodeWithTag("tab.Drinks").assertDoesNotExist()

        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.drinks"))
        composeRule.onNodeWithTag("tab.Drinks").assertIsSelected()
    }

    @Test
    fun beanLinkedProfileOpensInsideBeansAndBackReturnsToBeanDetail() {
        assumeTrue(BuildConfig.DEMO_MODE)
        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Drinks"), timeoutMillis = 10_000)
        val (drink, _) = awaitDemoDrinkProfile()
        val application = composeRule.activity.application as BochoyGrinderApp
        val suffix = System.currentTimeMillis()
        val bean = runBlocking {
            application.container.repository.addBean("根导航豆子 $suffix")
        }
        val profile = runBlocking {
            application.container.repository.addProfile(
                name = "根导航配置 $suffix",
                drinkId = drink.id,
                beanIds = listOf(bean.id),
                grinderId = DemoSeed.DEMO_GRINDER_ID,
            )
        }

        composeRule.waitUntilExactlyOneExists(hasTestTag("tab.Beans"), timeoutMillis = 10_000)
        composeRule.onNodeWithTag("tab.Beans").performClick()
        composeRule.onNodeWithTag("beans.search.toggle").performClick()
        composeRule.onNodeWithTag("beans.search.input").performTextInput(bean.name)
        composeRule.waitUntilExactlyOneExists(hasTestTag("bean.card.${bean.id}"))
        composeRule.onNodeWithTag("bean.card.${bean.id}").performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.bean.detail"))
        composeRule.onNodeWithTag("tab.Beans").assertDoesNotExist()

        composeRule.onNodeWithTag("bean.profile.${profile.id}").performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.profileDetail"))
        composeRule.onNodeWithTag("tab.Beans").assertDoesNotExist()

        Espresso.pressBack()
        composeRule.waitUntilDoesNotExist(hasTestTag("screen.profileDetail"), timeoutMillis = 10_000)
        composeRule.waitUntilExactlyOneExists(hasTestTag("screen.bean.detail"))
        composeRule.onNodeWithTag("screen.profileDetail").assertDoesNotExist()
        composeRule.onNodeWithTag("tab.Beans").assertDoesNotExist()

        Espresso.pressBack()
        composeRule.waitUntilExactlyOneExists(hasTestTag("bean.card.${bean.id}"))
        composeRule.onNodeWithTag("tab.Beans").assertIsSelected()
    }

    private fun awaitDemoDrinkProfile(): Pair<Drink, GrindProfile> {
        val application = composeRule.activity.application as BochoyGrinderApp
        return runBlocking {
            withTimeout(10_000) {
                val drink = application.container.repository.drinks.first { drinks ->
                    drinks.any { it.name == DemoSeed.DRINK_NAME }
                }.first { it.name == DemoSeed.DRINK_NAME }
                val profile = application.container.repository.profiles.first { profiles ->
                    profiles.any { it.name == DemoSeed.PROFILE_NAME }
                }.first { it.name == DemoSeed.PROFILE_NAME }
                drink to profile
            }
        }
    }
}
