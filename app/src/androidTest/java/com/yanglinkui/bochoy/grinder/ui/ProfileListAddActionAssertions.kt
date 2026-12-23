package com.yanglinkui.bochoy.grinder.ui

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals

fun ComposeContentTestRule.assertProfileListAddActionGeometry(actionTag: String) {
    val action = onNodeWithTag(actionTag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val icon = onNodeWithTag("profile.listAddAction.icon", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot
    val label = onNodeWithTag("profile.listAddAction.label", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot
    val displayDensity = InstrumentationRegistry.getInstrumentation().targetContext
        .resources.displayMetrics.density

    assertEquals(83f * displayDensity, action.height, 1f)
    val contentCenter = (minOf(icon.left, label.left) + maxOf(icon.right, label.right)) / 2f
    assertEquals(action.center.x, contentCenter, 1f)
}
