package com.yanglinkui.bochoy.grinder.ui.drinks

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.domain.DrinkIconDraft
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DrinksRouteCodecTest {

    private val permissiveScope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    @Test
    fun routeStackCodecRoundTripsAllRouteKinds() {
        val drinkId = UUID.randomUUID()
        val profileId = UUID.randomUUID()
        val stack: List<DrinksRoute> = listOf(
            DrinksRoute.Home,
            DrinksRoute.DrinkDetail(drinkId),
            DrinksRoute.ProfileDetail(drinkId, profileId, allowsStepStructureEditing = true),
            DrinksRoute.ProfileDetail(drinkId, profileId, allowsStepStructureEditing = false),
            DrinksRoute.NewProfile(drinkId),
            DrinksRoute.EditDrink(drinkId),
            DrinksRoute.NewDrink,
        )
        val state: MutableState<List<DrinksRoute>> = mutableStateOf(stack)
        val saved = DrinksRouteStackSaver.run { permissiveScope.save(state) }
        assertNotNull(saved)
        val restored = DrinksRouteStackSaver.restore(saved!!)
        assertEquals(stack, restored?.value)
    }

    @Test
    fun routeCodecRejectsMalformedInput() {
        assertNull(decodeDrinksRoute(""))
        assertNull(decodeDrinksRoute("unknown"))
        assertNull(decodeDrinksRoute("drink_detail|not-a-uuid"))
        assertNull(decodeDrinksRoute("profile_detail|${UUID.randomUUID()}|${UUID.randomUUID()}|maybe"))
        assertNull(decodeDrinksRoute("profile_detail|${UUID.randomUUID()}||true"))
    }

    @Test
    fun drinkIconDraftSaverRoundTripsAllVariants() {
        val drafts = listOf(
            DrinkIconDraft.Automatic,
            DrinkIconDraft.Bundled(DrinkDefaultImage.flatWhite),
            DrinkIconDraft.Custom("drink/custom-1.jpg"),
            DrinkIconDraft.PendingCustom(byteArrayOf(1, 2, 3, 4)),
        )
        for (draft in drafts) {
            val saved = DrinkIconDraftSaver.run { permissiveScope.save(mutableStateOf(draft)) }
            assertNotNull(saved)
            assertEquals(draft, DrinkIconDraftSaver.restore(saved!!)?.value)
        }
    }
}
