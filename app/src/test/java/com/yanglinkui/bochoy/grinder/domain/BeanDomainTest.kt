package com.yanglinkui.bochoy.grinder.domain

import java.util.UUID
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeanDomainTest {

    @Test
    fun `palette contains the exact seven soft colors`() {
        assertEquals(
            listOf("#4a6fa5", "#a6533f", "#687a2f", "#835a96", "#337b77", "#9a6b1f", "#b5526b"),
            BeanPalette.colors,
        )
        val random = Random(42)
        repeat(50) {
            assertTrue(BeanPalette.randomColor(random) in BeanPalette.colors)
        }
    }

    @Test
    fun `sorted puts active before finished and createdAt ascending within groups`() {
        val a = Bean(name = "A", color = "#4a6fa5", createdAt = 100)
        val b = Bean(name = "B", color = "#4a6fa5", createdAt = 50, isFinished = true)
        val c = Bean(name = "C", color = "#4a6fa5", createdAt = 300)
        val d = Bean(name = "D", color = "#4a6fa5", createdAt = 10, isFinished = true)
        val a2 = Bean(name = "A2", color = "#4a6fa5", createdAt = 100)

        val sorted = BeanRules.sorted(listOf(c, b, a, d, a2))
        assertEquals(listOf("A", "A2", "C", "D", "B"), sorted.map { it.name })
    }

    @Test
    fun `search matches name roaster and associated drink names case-insensitively`() {
        val linked = Bean(name = "Gesha 瑰夏", roaster = "Archers", color = "#4a6fa5")
        val other = Bean(name = "Kenya", roaster = "Other", color = "#4a6fa5")
        val drink = Drink(name = "周末手冲", sortOrder = 0)
        val profile = GrindProfile(name = "标准", drinkId = drink.id, beanIds = listOf(linked.id))
        val beans = listOf(linked, other)
        val profiles = listOf(profile)
        val drinks = listOf(drink)

        assertEquals(listOf(linked.id), BeanRules.search(beans, "  ges ", profiles, drinks).map { it.id })
        assertEquals(listOf(linked.id), BeanRules.search(beans, "ARCH", profiles, drinks).map { it.id })
        assertEquals(listOf(linked.id), BeanRules.search(beans, "手冲", profiles, drinks).map { it.id })
        assertTrue(BeanRules.search(beans, "missing", profiles, drinks).isEmpty())
        assertEquals(beans, BeanRules.search(beans, "   ", profiles, drinks))
    }

    @Test
    fun `rating state defaults to zero and validates scores`() {
        val unrated = Bean(name = "瑰夏", color = "#4a6fa5")
        val empty = BeanRatingState(unrated)
        assertEquals(BeanRatingState(0, 0, 0, 0, 0), empty)
        assertFalse(empty.canSave)

        val rated = unrated.copy(rating = 4, acidity = 5, sweetness = 4, bitterness = 2, astringency = 1)
        assertEquals(BeanRatingState(4, 5, 4, 2, 1), BeanRatingState(rated))
        assertTrue(BeanRatingState(rated).canSave)

        BeanRules.requireValidOverall(null)
        BeanRules.requireValidOverall(1)
        BeanRules.requireValidOverall(5)
        BeanRules.requireValidTasteScore(0)
        BeanRules.requireValidTasteScore(5)
        assertThrowsDomain(DomainError.InvalidRating) { BeanRules.requireValidOverall(0) }
        assertThrowsDomain(DomainError.InvalidRating) { BeanRules.requireValidOverall(6) }
        assertThrowsDomain(DomainError.InvalidRating) { BeanRules.requireValidTasteScore(6) }
    }

    @Test
    fun `masonry columns alternate and aspect ratios wrap sequence`() {
        assertEquals(listOf(listOf(0, 2, 4), listOf(1, 3)), BeanMasonryLayout.columnIndices(5))
        assertEquals(listOf(emptyList<Int>(), emptyList<Int>()), BeanMasonryLayout.columnIndices(0))

        val base = listOf(0.82, 1.08, 0.72, 0.96, 0.78, 1.16)
        base.forEachIndexed { index, ratio ->
            assertEquals(ratio * 0.92, BeanMasonryLayout.photoAspectRatio(index), 1e-9)
        }
        assertEquals(base[0] * 0.92, BeanMasonryLayout.photoAspectRatio(6), 1e-9)
    }

    private fun assertThrowsDomain(expected: DomainError, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected DomainValidationException($expected)")
        } catch (e: DomainValidationException) {
            assertEquals(expected, e.error)
        }
    }
}
