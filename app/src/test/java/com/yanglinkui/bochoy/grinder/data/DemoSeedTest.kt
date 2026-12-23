package com.yanglinkui.bochoy.grinder.data

import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import org.junit.Assert.assertEquals
import org.junit.Test

class DemoSeedTest {

    @Test
    fun `demo seed factories define latte profile 830 1200 88 18 and CRYSTAL-E57C`() {
        val drink = DemoSeed.demoDrink()
        val profile = DemoSeed.demoProfile(drinkId = drink.id)
        val grinder = DemoSeed.demoGrinder()

        assertEquals("拿铁", drink.name)
        assertEquals(DrinkDefaultImage.latte, drink.icon?.let { (it as com.yanglinkui.bochoy.grinder.domain.DrinkIcon.Bundled).image })
        assertEquals("拿铁标准", profile.name)
        assertEquals(drink.id, profile.drinkId)
        assertEquals(grinder.id, profile.grinderId)
        assertEquals(830, profile.grind)
        assertEquals(1200, profile.motor)
        assertEquals(88, profile.feed)
        assertEquals(18.0, profile.doseGrams)
        assertEquals("CRYSTAL-E57C", grinder.name)
        assertEquals(DemoSeed.DEMO_TRANSPORT_ADDRESS, grinder.transportAddress)
    }
}
