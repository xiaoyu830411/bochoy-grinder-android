package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DrinkDomainTest {

    @Test
    fun `blank drink name is rejected`() {
        for (bad in listOf("", "   ", "\n\t")) {
            try {
                DrinkRules.normalizeName(bad)
                fail("Expected BlankName for '$bad'")
            } catch (e: DomainValidationException) {
                assertEquals(DomainError.BlankName, e.error)
            }
        }
    }

    @Test
    fun `drink name uniqueness is exact case-sensitive excluding self`() {
        val latte = Drink(name = "拿铁", sortOrder = 0)
        val english = Drink(name = "Latte", sortOrder = 1)
        val drinks = listOf(latte, english)

        assertTrue(DrinkRules.isNameTaken(drinks, "  拿铁 \n"))
        assertFalse(DrinkRules.isNameTaken(drinks, "LATTE"))
        assertTrue(DrinkRules.isNameTaken(drinks, "Latte"))
        assertFalse(DrinkRules.isNameTaken(drinks, "拿铁", excludingId = latte.id))
        assertTrue(DrinkRules.isNameTaken(drinks, "拿铁", excludingId = english.id))
    }

    @Test
    fun `twelve default images expose exact raw ids and drawable names`() {
        assertEquals(12, DrinkDefaultImage.entries.size)
        assertEquals(
            listOf(
                "iced-americano", "iced-latte", "iced-lemon-tea", "flat-white",
                "caramel-macchiato", "cappuccino", "cold-brew", "mocha", "latte",
                "hot-americano", "espresso", "bubble-milk-tea",
            ),
            DrinkDefaultImage.entries.map { it.rawId },
        )
        for (image in DrinkDefaultImage.entries) {
            assertEquals("drink_" + image.rawId.replace('-', '_'), image.drawableName)
            assertEquals(image, DrinkDefaultImage.fromRawId(image.rawId))
        }
        assertNull(DrinkDefaultImage.fromRawId("unknown"))
        assertNull(DrinkDefaultImage.fromRawId(null))
    }

    @Test
    fun `exact chinese and english aliases match all twelve images`() {
        val cases = listOf(
            "冰美式咖啡" to DrinkDefaultImage.icedAmericano,
            "冰美式" to DrinkDefaultImage.icedAmericano,
            "冰拿铁" to DrinkDefaultImage.icedLatte,
            "冰柠红茶" to DrinkDefaultImage.icedLemonTea,
            "馥芮白" to DrinkDefaultImage.flatWhite,
            "焦糖玛奇朵" to DrinkDefaultImage.caramelMacchiato,
            "卡布奇诺" to DrinkDefaultImage.cappuccino,
            "冷萃咖啡" to DrinkDefaultImage.coldBrew,
            "冷萃" to DrinkDefaultImage.coldBrew,
            "摩卡咖啡" to DrinkDefaultImage.mocha,
            "摩卡" to DrinkDefaultImage.mocha,
            "拿铁咖啡" to DrinkDefaultImage.latte,
            "拿铁" to DrinkDefaultImage.latte,
            "热美式咖啡" to DrinkDefaultImage.hotAmericano,
            "热美式" to DrinkDefaultImage.hotAmericano,
            "意式浓缩咖啡" to DrinkDefaultImage.espresso,
            "意式浓缩" to DrinkDefaultImage.espresso,
            "珍珠奶茶" to DrinkDefaultImage.bubbleMilkTea,
            "Iced Americano" to DrinkDefaultImage.icedAmericano,
            "Iced Latte" to DrinkDefaultImage.icedLatte,
            "Iced Lemon Tea" to DrinkDefaultImage.icedLemonTea,
            "Flat White" to DrinkDefaultImage.flatWhite,
            "Caramel Macchiato" to DrinkDefaultImage.caramelMacchiato,
            "Cappuccino" to DrinkDefaultImage.cappuccino,
            "Cold Brew" to DrinkDefaultImage.coldBrew,
            "Mocha" to DrinkDefaultImage.mocha,
            "Latte" to DrinkDefaultImage.latte,
            "Hot Americano" to DrinkDefaultImage.hotAmericano,
            "Espresso" to DrinkDefaultImage.espresso,
            "Bubble Milk Tea" to DrinkDefaultImage.bubbleMilkTea,
            "  拿铁咖啡 \n" to DrinkDefaultImage.latte,
            "FLAT WHITE" to DrinkDefaultImage.flatWhite,
            "iced latte" to DrinkDefaultImage.icedLatte,
        )
        for ((name, expected) in cases) {
            assertEquals("Alias '$name'", expected, DrinkDefaultImage.matching(name))
        }
    }

    @Test
    fun `partial or decorated names never match`() {
        for (name in listOf("燕麦拿铁", "Latte Macchiato", "冰 美式", "我的拿铁", "")) {
            assertNull("Should not match '$name'", DrinkDefaultImage.matching(name))
        }
    }

    @Test
    fun `automatic rematches on rename while bundled and custom stay fixed`() {
        val auto = Drink(name = "拿铁")
        assertEquals(DrinkIcon.Bundled(DrinkDefaultImage.latte), auto.icon)

        val renamed = auto.copy(name = "冷萃")
        assertEquals(DrinkIcon.Bundled(DrinkDefaultImage.coldBrew), renamed.icon)
        assertNull(renamed.copy(name = "燕麦拿铁").icon)

        val bundled = auto.copy(bundledIcon = DrinkDefaultImage.espresso, name = "冷萃")
        assertEquals(DrinkIcon.Bundled(DrinkDefaultImage.espresso), bundled.icon)

        val custom = auto.copy(customIconPath = "custom.jpg", name = "冷萃")
        assertEquals(DrinkIcon.Custom("custom.jpg"), custom.icon)
    }

    @Test
    fun `form draft resolves preview without mutating original drink`() {
        val drink = Drink(name = "拿铁", bundledIcon = DrinkDefaultImage.latte)
        val form = DrinkFormState(drink)
        form.name = "摩卡"
        assertEquals(DrinkIcon.Bundled(DrinkDefaultImage.latte), form.resolvedIcon())

        form.iconDraft = DrinkIconDraft.Automatic
        assertEquals(DrinkIcon.Bundled(DrinkDefaultImage.mocha), form.resolvedIcon())
        assertEquals(DrinkDefaultImage.latte, drink.bundledIcon)

        form.name = "   "
        assertFalse(form.canSave)
        assertNull(form.resolvedIcon())
    }

    @Test
    fun `fallback icon follows prototype rules`() {
        assertEquals(DrinkFallbackIcon.glassWater, drinkFallbackIcon("手冲咖啡", 0))
        assertEquals(DrinkFallbackIcon.cupSoda, drinkFallbackIcon("美式", 0))
        assertEquals(DrinkFallbackIcon.coffee, drinkFallbackIcon("特调", 2))
        assertEquals(DrinkFallbackIcon.cupSoda, drinkFallbackIcon("特调", 3))
    }

    @Test
    fun `reorderedIds moves item without mutating input`() {
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        val c = UUID.randomUUID()
        val original = listOf(a, b, c)
        assertEquals(listOf(c, a, b), DrinkRules.reorderedIds(original, 2, 0))
        assertEquals(listOf(b, c, a), DrinkRules.reorderedIds(original, 0, 5))
        assertEquals(listOf(a, b, c), original)
    }
}
