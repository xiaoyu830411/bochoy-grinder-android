package com.yanglinkui.bochoy.grinder.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.R
import com.yanglinkui.bochoy.grinder.domain.Grinder
import com.yanglinkui.bochoy.grinder.ui.theme.BochoyGrinderTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileAssociationSheetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun acceptAndDismissAreDistinctAndCallerControlsVisibility() {
        val grinder = Grinder(
            id = UUID.randomUUID(),
            name = "CRYSTAL-C33",
            transportAddress = "02:00:00:00:0C:33",
        )
        var visible by mutableStateOf(true)
        var accepts = 0
        var dismisses = 0
        composeRule.setContent {
            BochoyGrinderTheme {
                if (visible) {
                    ProfileAssociationSheet(
                        grinder = grinder,
                        unassignedProfileCount = 2,
                        onAccept = {
                            accepts++
                            visible = false
                        },
                        onDismiss = {
                            dismisses++
                            visible = false
                        },
                    )
                }
            }
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.onNodeWithTag("profiles.associate.sheet").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.profiles_associate_new_count, 2))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("profiles.associate.accept").performClick()
        composeRule.onNodeWithTag("profiles.associate.sheet").assertDoesNotExist()
        assertEquals(1, accepts)
        assertEquals(0, dismisses)

        composeRule.runOnIdle { visible = true }
        composeRule.onNodeWithTag("profiles.associate.dismiss").performClick()
        composeRule.onNodeWithTag("profiles.associate.sheet").assertDoesNotExist()
        assertEquals(1, accepts)
        assertEquals(1, dismisses)
    }
}
