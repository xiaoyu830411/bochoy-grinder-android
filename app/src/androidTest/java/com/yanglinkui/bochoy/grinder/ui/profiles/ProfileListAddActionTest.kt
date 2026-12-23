package com.yanglinkui.bochoy.grinder.ui.profiles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.ui.assertProfileListAddActionGeometry
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileListAddActionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun matchesFrozenIosGeometryCentersContentAndKeepsClickAction() {
        var clicks = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                Box(modifier = Modifier.width(360.dp)) {
                    ProfileListAddAction(
                        text = "New Grind Profile",
                        onClick = { clicks += 1 },
                        modifier = Modifier.testTag("profile.action"),
                    )
                }
            }
        }

        composeRule.assertProfileListAddActionGeometry("profile.action")
        composeRule.onNodeWithTag("profile.action").performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun doubleFontScaleGrowsRowAndKeepsWrappedContentInside() {
        composeRule.setContent {
            BochoyGrinderTheme {
                val currentDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        density = currentDensity.density,
                        fontScale = 2.0f,
                    ),
                ) {
                    Box(modifier = Modifier.width(320.dp)) {
                        ProfileListAddAction(
                            text = "Associate Grind Profile",
                            onClick = {},
                            modifier = Modifier.testTag("profile.action.largeFont"),
                        )
                    }
                }
            }
        }

        val action = composeRule.onNodeWithTag("profile.action.largeFont", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val labelInteraction = composeRule.onNodeWithTag(
            "profile.listAddAction.label",
            useUnmergedTree = true,
        )
        val label = labelInteraction.fetchSemanticsNode().boundsInRoot
        val displayDensity = InstrumentationRegistry.getInstrumentation().targetContext
            .resources.displayMetrics.density

        assertTrue(action.height > 83f * displayDensity + 1f)
        assertTrue(label.left >= action.left - 1f)
        assertTrue(label.right <= action.right + 1f)
        assertTrue(label.top >= action.top - 1f)
        assertTrue(label.bottom <= action.bottom + 1f)
        labelInteraction.assertIsDisplayed()
    }
}
