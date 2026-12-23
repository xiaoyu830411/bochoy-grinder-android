package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID

/**
 * Deterministic demo-mode seed definitions (latte drink, standard latte profile, and the
 * demo CRYSTAL-E57C grinder). Pure factories only; see `data/DemoSeeder.kt` for idempotent
 * persistence. Real mode never seeds sample data.
 */
object DemoSeed {
    const val DRINK_NAME = "拿铁"
    const val PROFILE_NAME = "拿铁标准"
    const val GRINDER_NAME = "CRYSTAL-E57C"

    /** Stable local UUID for the demo grinder registration. */
    val DEMO_GRINDER_ID: UUID = UUID.fromString("00000000-0000-0000-0000-00000000e57c")

    /** Stable fake Bluetooth transport address for the demo grinder. */
    const val DEMO_TRANSPORT_ADDRESS = "02:00:00:00:E5:7C"

    val LATTE_STEP = GrindStep(
        grind = 830,
        motor = 1200,
        feed = 88,
        doseGrams = 18.0,
    )

    fun demoDrink(id: UUID = UUID.randomUUID()): Drink = Drink(
        id = id,
        name = DRINK_NAME,
        sortOrder = 0,
        bundledIcon = DrinkDefaultImage.latte,
    )

    fun demoProfile(
        drinkId: UUID,
        grinderId: UUID? = DEMO_GRINDER_ID,
        id: UUID = UUID.randomUUID(),
    ): GrindProfile = GrindProfile(
        id = id,
        name = PROFILE_NAME,
        drinkId = drinkId,
        beanIds = emptyList(),
        grinderId = grinderId,
        steps = listOf(LATTE_STEP),
    )

    fun demoGrinder(id: UUID = DEMO_GRINDER_ID): Grinder = Grinder(
        id = id,
        transportAddress = DEMO_TRANSPORT_ADDRESS,
        name = GRINDER_NAME,
    )
}
