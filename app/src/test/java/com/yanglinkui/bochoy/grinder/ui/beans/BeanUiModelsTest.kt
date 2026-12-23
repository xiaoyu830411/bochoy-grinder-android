package com.yanglinkui.bochoy.grinder.ui.beans

import com.yanglinkui.bochoy.grinder.domain.Bean
import com.yanglinkui.bochoy.grinder.domain.BeanMasonryLayout
import com.yanglinkui.bochoy.grinder.domain.BeanPalette
import com.yanglinkui.bochoy.grinder.domain.Drink
import com.yanglinkui.bochoy.grinder.domain.GrindProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeanUiModelsTest {

    @Test
    fun `bag label takes first segment before middle dot`() {
        assertEquals("Gesha", beanBagLabel("Gesha · Washed · 2026"))
        assertEquals("耶加雪菲", beanBagLabel("耶加雪菲"))
        assertEquals("Solo", beanBagLabel("Solo · "))
    }

    @Test
    fun `hex color parser handles rgb argb and invalid input`() {
        assertEquals(0xFF4A6FA5L, parseBeanColorArgb("#4a6fa5"))
        assertEquals(0xFF4A6FA5L, parseBeanColorArgb("4A6FA5"))
        assertEquals(0x804A6FA5L, parseBeanColorArgb("#804a6fa5"))
        assertEquals(0xFF123456L, parseBeanColorArgb("not-a-color", 0xFF123456L))
        assertEquals(0xFF123456L, parseBeanColorArgb("#12345", 0xFF123456L))
        assertEquals(0xFF123456L, parseBeanColorArgb("#gggggg", 0xFF123456L))
    }

    @Test
    fun `card items sort active before finished, search drink names and count profiles`() {
        val activeOld = Bean(name = "Alpha", roaster = "Roaster A", color = "#4a6fa5", createdAt = 100)
        val activeNew = Bean(name = "Beta", roaster = "Roaster B", color = "#a6533f", createdAt = 200)
        val finished = Bean(
            name = "Gamma",
            roaster = "Roaster C",
            color = "#687a2f",
            createdAt = 50,
            isFinished = true,
        )
        val drink = Drink(name = "周末手冲", sortOrder = 0)
        val p1 = GrindProfile(name = "P1", drinkId = drink.id, beanIds = listOf(activeOld.id, finished.id))
        val p2 = GrindProfile(name = "P2", drinkId = drink.id, beanIds = listOf(activeOld.id))
        val p3 = GrindProfile(name = "P3", drinkId = drink.id, beanIds = listOf(activeOld.id, activeOld.id))
        val profiles = listOf(p1, p2, p3)
        val beans = listOf(finished, activeNew, activeOld)

        val all = buildBeanCardItems(beans, profiles, listOf(drink), query = "  ")
        assertEquals(listOf(activeOld.id, activeNew.id, finished.id), all.map { it.id })
        assertEquals(listOf(3, 0, 1), all.map { it.profileCount })
        all.forEachIndexed { index, item ->
            assertEquals(BeanMasonryLayout.photoAspectRatio(index).toFloat(), item.photoAspectRatio)
        }

        val byDrink = buildBeanCardItems(beans, profiles, listOf(drink), query = "手冲")
        assertEquals(listOf(activeOld.id, finished.id), byDrink.map { it.id })

        val byRoaster = buildBeanCardItems(beans, profiles, listOf(drink), query = "roaster b")
        assertEquals(listOf(activeNew.id), byRoaster.map { it.id })

        assertTrue(buildBeanCardItems(beans, profiles, listOf(drink), query = "missing").isEmpty())
    }

    @Test
    fun `form draft validates trimmed name and tracks photo replacement and clear`() {
        val blank = BeanFormDraft(name = "   ")
        assertFalse(blank.canSave)

        val draft = BeanFormDraft(name = "  瑰夏  ", roaster = "  Archers ")
        assertTrue(draft.canSave)
        assertEquals("瑰夏", draft.trimmedName)
        assertEquals("Archers", draft.trimmedRoaster)
        assertFalse(draft.hasPendingPhoto)

        val bytes = byteArrayOf(1, 2, 3)
        val withPhoto = draft.withPickedPhoto(bytes)
        assertTrue(withPhoto.hasPendingPhoto)
        assertFalse(withPhoto.clearExistingPhoto)
        assertEquals(withPhoto, draft.withPickedPhoto(byteArrayOf(1, 2, 3)))

        val cleared = withPhoto.withClearedPhoto()
        assertFalse(cleared.hasPendingPhoto)
        assertTrue(cleared.clearExistingPhoto)

        val reset = cleared.reset("#337b77")
        assertEquals("", reset.name)
        assertEquals("", reset.roaster)
        assertNull(reset.photoBytes)
        assertFalse(reset.clearExistingPhoto)
        assertEquals("#337b77", reset.color)
        assertTrue(reset.color in BeanPalette.colors)
    }

    @Test
    fun `edit draft loads bean fields and clear flag resets on new pick`() {
        val bean = Bean(
            name = "Kenya",
            roaster = "TT",
            color = "#835a96",
            isFinished = true,
            photoPath = "photo.jpg",
        )
        val edit = BeanFormDraft.from(bean)
        assertEquals("Kenya", edit.name)
        assertEquals("TT", edit.roaster)
        assertTrue(edit.isFinished)
        assertFalse(edit.clearExistingPhoto)

        val cleared = edit.withClearedPhoto()
        assertTrue(cleared.clearExistingPhoto)
        val repicked = cleared.withPickedPhoto(byteArrayOf(9))
        assertFalse(repicked.clearExistingPhoto)
        assertNotEquals(cleared, repicked)
    }

    @Test
    fun `rating draft enforces 1 to 5 overall and taste ranges`() {
        val bean = Bean(name = "瑰夏", color = "#4a6fa5")
        val initial = BeanRatingDraft.from(bean)
        assertEquals(0, initial.overall)
        assertFalse(initial.canSave)
        assertNull(initial.toRatingState())

        // Out-of-range selections are ignored.
        assertEquals(initial, initial.selectOverall(0))
        assertEquals(initial, initial.selectOverall(6))
        assertEquals(initial, initial.selectTaste(BeanTasteDimension.Acidity, 0))
        assertEquals(initial, initial.selectTaste(BeanTasteDimension.Acidity, 6))

        val rated = initial
            .selectOverall(5)
            .selectTaste(BeanTasteDimension.Acidity, 4)
            .selectTaste(BeanTasteDimension.Sweetness, 5)
            .selectTaste(BeanTasteDimension.Bitterness, 2)
            .selectTaste(BeanTasteDimension.Astringency, 1)

        assertTrue(rated.canSave)
        assertEquals(4, rated.scoreOf(BeanTasteDimension.Acidity))
        assertEquals(5, rated.scoreOf(BeanTasteDimension.Sweetness))
        assertEquals(2, rated.scoreOf(BeanTasteDimension.Bitterness))
        assertEquals(1, rated.scoreOf(BeanTasteDimension.Astringency))
        val state = rated.toRatingState()!!
        assertEquals(5, state.overall)
        assertTrue(state.canSave)
    }
}
