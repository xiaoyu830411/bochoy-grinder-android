package com.yanglinkui.bochoy.grinder.data

import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import com.yanglinkui.bochoy.grinder.domain.Grinder

data class DemoSeedResult(
    val drink: Drink,
    val profile: GrindProfile,
    val grinder: Grinder,
)

/**
 * Idempotent demo-mode seed helper (latte + latte profile 830/1200/88/18 + CRYSTAL-E57C).
 * Call explicitly from demo-mode wiring only; real mode and UI containers are untouched.
 */
suspend fun LibraryRepository.ensureDemoSeeded(): DemoSeedResult {
    var grinder = registerGrinder(
        transportAddress = DemoSeed.DEMO_TRANSPORT_ADDRESS,
        name = DemoSeed.GRINDER_NAME,
        id = DemoSeed.DEMO_GRINDER_ID,
    )
    if (getDefaultGrinder() == null) {
        grinder = setDefaultGrinder(grinder.id)
    }
    val drinks = getDrinks()
    val existingDrink = drinks.firstOrNull()
    if (existingDrink != null) {
        val profiles = getProfiles()
        val profile = profiles.firstOrNull { it.drinkId == existingDrink.id }
            ?: profiles.firstOrNull()
            ?: addProfile(
                name = DemoSeed.PROFILE_NAME,
                drinkId = existingDrink.id,
                grinderId = grinder.id,
            )
        val linkedProfile = if (profile.grinderId == null) {
            saveProfile(
                id = profile.id,
                stepPlan = profile.stepPlan,
                grinderId = grinder.id,
                updateGrinderAssociation = true,
            )
        } else {
            profile
        }
        return DemoSeedResult(existingDrink, linkedProfile, grinder)
    }
    val drink = addDrink(DemoSeed.DRINK_NAME)
    val profile = addProfile(
        name = DemoSeed.PROFILE_NAME,
        drinkId = drink.id,
        grinderId = grinder.id,
    )
    return DemoSeedResult(drink, profile, grinder)
}
