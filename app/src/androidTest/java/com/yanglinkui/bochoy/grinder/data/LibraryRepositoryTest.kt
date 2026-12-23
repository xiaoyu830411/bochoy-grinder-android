package com.yanglinkui.bochoy.grinder.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.local.DomainConverters
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.domain.BeanPalette
import com.yanglinkui.bochoy.grinder.domain.DemoSeed
import com.yanglinkui.bochoy.grinder.domain.DomainError
import com.yanglinkui.bochoy.grinder.domain.DomainValidationException
import com.yanglinkui.bochoy.grinder.domain.DrinkDefaultImage
import com.yanglinkui.bochoy.grinder.domain.DrinkIcon
import com.yanglinkui.bochoy.grinder.domain.DrinkIconDraft
import com.yanglinkui.bochoy.grinder.domain.GrindParameters
import com.yanglinkui.bochoy.grinder.domain.GrindStep
import com.yanglinkui.bochoy.grinder.domain.GrindStepPlan
import com.yanglinkui.bochoy.grinder.domain.NewProfileDraft
import com.yanglinkui.bochoy.grinder.domain.RecordFactory
import com.yanglinkui.bochoy.grinder.domain.RecordOrigin
import com.yanglinkui.bochoy.grinder.domain.RunStatus
import com.yanglinkui.bochoy.grinder.domain.RunStepSnapshot
import com.yanglinkui.bochoy.grinder.domain.SessionOrigin
import com.yanglinkui.bochoy.grinder.domain.SessionSummary
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryRepositoryTest {

    private lateinit var db: BochoyDatabase
    private lateinit var photoRoot: java.io.File
    private lateinit var photoStore: PhotoStore
    private lateinit var repo: LibraryRepository

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, BochoyDatabase::class.java)
            .addTypeConverter(DomainConverters())
            .build()
        photoRoot = Files.createTempDirectory("bochoy-repo-photos").toFile()
        photoStore = PhotoStore(photoRoot)
        repo = LibraryRepository(db, photoStore)
    }

    @After
    fun tearDown() {
        db.close()
        photoRoot.deleteRecursively()
    }

    @Test
    fun drinkCrudEnforcesTrimmedCaseSensitiveUniqueNamesAndIconCleanup() = runTest {
        val customBytes = solidJpeg(1200, 800)
        val latte = repo.addDrink("  拿铁  ", DrinkIconDraft.PendingCustom(customBytes))
        assertEquals("拿铁", latte.name)
        assertEquals(0, latte.sortOrder)
        assertTrue(photoStore.exists(PhotoStore.PhotoKind.Drink, latte.customIconPath))

        // Case-sensitive: "latte" is distinct from "拿铁", exact duplicate is rejected.
        val english = repo.addDrink("latte")
        assertEquals(1, english.sortOrder)
        assertDomainError(DomainError.DuplicateDrinkName) { repo.addDrink(" 拿铁 ") }

        // Editing self with its own name succeeds; renaming to another drink's name fails.
        val renamed = repo.updateDrink(latte.id, "拿铁", DrinkIconDraft.Bundled(DrinkDefaultImage.latte))
        assertFalse(photoStore.exists(PhotoStore.PhotoKind.Drink, latte.customIconPath))
        assertEquals(DrinkIcon.Bundled(DrinkDefaultImage.latte), renamed.icon)
        assertDomainError(DomainError.DuplicateDrinkName) {
            repo.updateDrink(english.id, "拿铁", DrinkIconDraft.Automatic)
        }

        val reordered = repo.applyDrinkOrder(listOf(english.id, latte.id))
        assertEquals(listOf(english.id, latte.id), repo.drinks.first().map { it.id })
        repo.moveDrink(english.id, 1)
        assertEquals(listOf(latte.id, english.id), repo.drinks.first().map { it.id })
    }

    @Test
    fun deleteDrinkCascadesProfilesDeletesCustomImageAndPreservesRecordSnapshots() = runTest {
        val drink = repo.addDrink("拿铁", DrinkIconDraft.PendingCustom(solidJpeg(300, 300)))
        val profile = repo.addProfile("标准", drink.id)
        val record = repo.insertRecord(
            RecordFactory.makeAutoRecord(
                SessionSummary(SessionOrigin.appInitiated, false, 1_000L, 2_000L),
                GrindStep.DEFAULT,
                RecordFactory.ConfigContext(
                    configId = profile.id, configName = profile.name, drinkName = drink.name,
                    grinderName = "CRYSTAL-E57C",
                ),
            )!!,
        )

        repo.deleteDrink(drink.id)

        assertNull(repo.getDrink(drink.id))
        assertTrue(repo.getProfiles().isEmpty())
        assertFalse(photoStore.exists(PhotoStore.PhotoKind.Drink, drink.customIconPath))
        val preserved = repo.getRecord(record.id)!!
        assertEquals("拿铁", preserved.drinkName)
        assertEquals("标准", preserved.configName)
        assertEquals("CRYSTAL-E57C", preserved.grinderName)
    }

    @Test
    fun beanCrudLinksPhotosSearchAndDeletionCleanup() = runTest {
        val bean = repo.addBean("  瑰夏  ", "  Archers  ", photoBytes = solidJpeg(2000, 1000))
        assertEquals("瑰夏", bean.name)
        assertEquals("Archers", bean.roaster)
        assertTrue(bean.color in BeanPalette.colors)
        assertTrue(photoStore.exists(PhotoStore.PhotoKind.Bean, bean.photoPath))

        val other = repo.addBean("Kenya")
        val drink = repo.addDrink("周末手冲")
        val profile = repo.addProfile("标准", drink.id)
        repo.linkBean(profile.id, bean.id)
        repo.linkBean(profile.id, other.id)
        repo.linkBean(profile.id, bean.id)
        assertEquals(listOf(bean.id, other.id), repo.getProfile(profile.id)!!.beanIds)

        assertEquals(listOf(bean.id), repo.searchBeans("arch").first().map { it.id })
        assertEquals(listOf(bean.id, other.id), repo.searchBeans("手冲").first().map { it.id })

        repo.toggleFavorite(bean.id)
        repo.toggleFinished(bean.id)
        assertTrue(repo.getBean(bean.id)!!.isFavorite)
        assertTrue(repo.getBean(bean.id)!!.isFinished)

        repo.deleteBean(bean.id)
        assertNull(repo.getBean(bean.id))
        assertEquals(listOf(other.id), repo.getProfile(profile.id)!!.beanIds)
        assertFalse(photoStore.exists(PhotoStore.PhotoKind.Bean, bean.photoPath))
    }

    @Test
    fun profileWizardAndMultiStepSaveNormalizeEveryDoseAndDeletePreservesHistory() = runTest {
        val drink = repo.addDrink("拿铁")
        val bean = repo.addBean("耶加")
        val grinder = repo.addGrinder("C4:5B:00:00:00:01", "  吧台磨  ")
        val draft = NewProfileDraft(
            name = "  两段  ",
            beanIds = listOf(bean.id, bean.id),
            grinderId = grinder.id,
            stepPlan = GrindStepPlan.of(
                listOf(
                    GrindStep(20, 1100, 60, 101.0),
                    GrindStep(50, 1200, 70, null),
                ),
            ),
        )
        val profile = repo.addProfile(draft, drink.id)
        assertEquals("两段", profile.name)
        assertEquals(listOf(bean.id), profile.beanIds)
        assertEquals(listOf(100.0, null), profile.steps.map { it.doseGrams })

        val saved = repo.saveProfile(
            profile.id,
            stepPlan = GrindStepPlan.of(
                listOf(
                    GrindStep(20, 1100, 60, 18.0),
                    GrindStep(50, 1200, 70, 0.5),
                    GrindStep(80, 1300, 80, null),
                ),
            ),
        )
        assertEquals(listOf(18.0, 1.0, null), saved.steps.map { it.doseGrams })

        val record = repo.recordMultiStepSession(
            snapshots = listOf(
                RunStepSnapshot(saved.steps[0], 1_000L, 1_020L, SessionOrigin.appInitiated, false),
            ),
            plannedStepCount = 3,
            status = RunStatus.incomplete,
            context = repo.buildConfigContext(saved),
        )!!
        repo.deleteProfile(profile.id)
        assertNull(repo.getProfile(profile.id))
        assertNotNull(repo.getRecord(record.id))
    }

    @Test
    fun grinderUnbindClearsProfileTargetAndPreservesRecords() = runTest {
        val drink = repo.addDrink("拿铁")
        val grinder = repo.addGrinder("C4:5B:00:00:00:02", "手冲磨")
        assertDomainError(DomainError.DuplicateGrinderAddress) {
            repo.addGrinder("C4:5B:00:00:00:02", "另一台")
        }
        assertDomainError(DomainError.NameTooLong) {
            repo.renameGrinder(grinder.id, "磨".repeat(21))
        }
        assertEquals("新名字", repo.renameGrinder(grinder.id, "  新名字  ").name)

        val profile = repo.addProfile("标准", drink.id, grinderId = grinder.id)
        val record = repo.recordAutoSession(
            SessionSummary(SessionOrigin.appInitiated, false, 1_000L, 2_000L),
            GrindStep.DEFAULT,
            RecordFactory.ConfigContext(grinderName = grinder.name),
        )!!

        repo.deleteGrinder(grinder.id)
        assertNull(repo.getGrinder(grinder.id))
        assertNull(repo.getProfile(profile.id)!!.grinderId)
        assertEquals("手冲磨", repo.getRecord(record.id)!!.grinderName)
    }

    @Test
    fun profileSaveDistinguishesUnchangedClearedAndTransferredGrinderAssociation() = runTest {
        val drink = repo.addDrink("拿铁")
        val first = repo.addGrinder("C4:5B:00:00:00:10", "一号")
        val second = repo.addGrinder("C4:5B:00:00:00:11", "二号")
        val profile = repo.addProfile("标准", drink.id, grinderId = first.id)

        val unchanged = repo.saveProfile(profile.id, GrindStepPlan.of(GrindStep(900, 1200, 88)))
        assertEquals(first.id, unchanged.grinderId)
        assertEquals(900, unchanged.grind)

        val legacyNull = repo.saveProfile(profile.id, unchanged.stepPlan, grinderId = null)
        assertEquals(first.id, legacyNull.grinderId)

        val cleared = repo.saveProfile(
            profile.id,
            unchanged.stepPlan,
            grinderId = null,
            updateGrinderAssociation = true,
        )
        assertNull(cleared.grinderId)

        val transferred = repo.saveProfile(
            profile.id,
            unchanged.stepPlan,
            grinderId = second.id,
            updateGrinderAssociation = true,
        )
        assertEquals(second.id, transferred.grinderId)
        assertDomainError(DomainError.MissingReference) {
            repo.saveProfile(
                profile.id,
                unchanged.stepPlan,
                grinderId = UUID.randomUUID(),
                updateGrinderAssociation = true,
            )
        }
        assertEquals(second.id, repo.getProfile(profile.id)!!.grinderId)
    }

    @Test
    fun defaultGrinderIsUniqueAndProfileOffersOnlyFillCurrentlyUnassignedRows() = runTest {
        val first = repo.addGrinder("C4:5B:00:00:00:20", "一号")
        val second = repo.addGrinder("C4:5B:00:00:00:21", "二号")
        assertTrue(first.isDefault)
        assertFalse(second.isDefault)
        assertEquals(first.id, repo.getDefaultGrinder()!!.id)

        assertEquals(second.id, repo.setDefaultGrinder(second.id).id)
        val afterSwitch = repo.getGrinders()
        assertEquals(1, afterSwitch.count { it.isDefault })
        assertFalse(afterSwitch.first { it.id == first.id }.isDefault)
        assertTrue(afterSwitch.first { it.id == second.id }.isDefault)

        val drink = repo.addDrink("拿铁")
        val unassigned = repo.addProfile("未关联", drink.id)
        val firstProfile = repo.addProfile("一号配置", drink.id, grinderId = first.id)
        val secondProfile = repo.addProfile("二号配置", drink.id, grinderId = second.id)
        val third = repo.addGrinder("C4:5B:00:00:00:22", "三号")
        repo.linkUnassignedProfiles(third.id)

        assertEquals(third.id, repo.getProfile(unassigned.id)!!.grinderId)
        assertEquals(first.id, repo.getProfile(firstProfile.id)!!.grinderId)
        assertEquals(second.id, repo.getProfile(secondProfile.id)!!.grinderId)
        assertEquals(second.id, repo.getDefaultGrinder()!!.id)
    }

    @Test
    fun grinderDeletionTransfersOnlySourceProfilesAndRequiresDefaultReplacementWhenNeeded() = runTest {
        val first = repo.addGrinder("C4:5B:00:00:00:30", "一号")
        val second = repo.addGrinder("C4:5B:00:00:00:31", "二号")
        val third = repo.addGrinder("C4:5B:00:00:00:32", "三号")
        val drink = repo.addDrink("拿铁")
        val firstProfile = repo.addProfile("一号配置", drink.id, grinderId = first.id)
        val secondProfile = repo.addProfile("二号配置", drink.id, grinderId = second.id)
        val thirdProfile = repo.addProfile("三号配置", drink.id, grinderId = third.id)
        val record = repo.insertRecord(
            RecordFactory.makeAutoRecord(
                SessionSummary(SessionOrigin.appInitiated, false, 1_000L, 2_000L),
                GrindStep.DEFAULT,
                RecordFactory.ConfigContext(grinderName = third.name),
            )!!,
        )

        // Two peers remain here, so deleting the default requires one valid explicit replacement.
        assertDomainError(DomainError.InvalidDefaultReplacement) {
            repo.deleteGrinder(first.id)
        }
        assertDomainError(DomainError.InvalidDefaultReplacement) {
            repo.deleteGrinder(first.id, replacementDefault = first.id)
        }
        assertNotNull(repo.getGrinder(first.id))

        repo.deleteGrinder(third.id, transferProfilesTo = second.id)
        assertEquals(second.id, repo.getProfile(thirdProfile.id)!!.grinderId)
        assertEquals(first.id, repo.getProfile(firstProfile.id)!!.grinderId)
        assertEquals(second.id, repo.getProfile(secondProfile.id)!!.grinderId)
        assertEquals(third.name, repo.getRecord(record.id)!!.grinderName)
        assertEquals(first.id, repo.getDefaultGrinder()!!.id)

        repo.deleteGrinder(first.id, replacementDefault = second.id)
        assertEquals(second.id, repo.getDefaultGrinder()!!.id)
        assertNull(repo.getProfile(firstProfile.id)!!.grinderId)

        repo.deleteGrinder(second.id)
        assertEquals(0, repo.getGrinders().size)
        assertNull(repo.getDefaultGrinder())
        val next = repo.addGrinder("C4:5B:00:00:00:33", "新设备")
        assertTrue(next.isDefault)
    }

    @Test
    fun deletingDefaultWithOneRemainingPromotesItWithoutAnExplicitChoice() = runTest {
        val first = repo.addGrinder("C4:5B:00:00:00:40", "一号")
        val second = repo.addGrinder("C4:5B:00:00:00:41", "二号")

        repo.deleteGrinder(first.id)

        assertEquals(second.id, repo.getDefaultGrinder()!!.id)
        assertTrue(repo.getGrinder(second.id)!!.isDefault)
    }

    @Test
    fun recordRulesPendingRecomputeAndManualMultiStepRejection() = runTest {
        val drink = repo.addDrink("拿铁")
        val single = repo.addProfile("单段", drink.id)
        val multi = repo.addProfile(
            "多段", drink.id,
            stepPlan = GrindStepPlan.of(listOf(GrindStep.DEFAULT, GrindStep.DEFAULT)),
        )
        val params = GrindParameters(830, 1200, 88)

        assertNull(repo.addManualRecordForProfile(multi, params, 1_000L, 2_000L, recordingEnabled = true))
        assertNull(repo.addManualRecordForProfile(single, params, 1_000L, 2_000L, recordingEnabled = false))

        val manual = repo.addManualRecordForProfile(single, params, 1_000L, 2_000L, recordingEnabled = true)!!
        assertEquals(RecordOrigin.manualReconciliation, manual.origin)
        assertNull(manual.grinderName)
        assertTrue(manual.pending)

        // Physical-only session does not auto-record.
        assertNull(
            repo.recordAutoSession(
                SessionSummary(SessionOrigin.physicalButton, false, 1_000L, 2_000L),
                GrindStep.DEFAULT,
                RecordFactory.ConfigContext.Empty,
            ),
        )

        // Quick-capture weights/temp/humidity keep the record pending.
        val quickSaved = repo.saveQuickCapture(manual.id, 18.0, 17.5, 24.0, 50.0)
        assertTrue(quickSaved.pending)

        // Rating/liquidWeight/brewTime/nonempty notes clear pending.
        val annotated = repo.saveRecordAnnotations(manual.id, rating = 4, liquidWeight = null, brewTime = null, notes = null)
        assertFalse(annotated.pending)
        assertEquals(setOf(manual.id), repo.currentRecordIds.first())
    }

    @Test
    fun demoSeedIsIdempotentAndCreatesLatteProfileAndDemoGrinder() = runTest {
        val first = repo.ensureDemoSeeded()
        val second = repo.ensureDemoSeeded()

        assertEquals(first.drink.id, second.drink.id)
        assertEquals(first.profile.id, second.profile.id)
        assertEquals(DemoSeed.DEMO_GRINDER_ID, first.grinder.id)
        assertEquals("拿铁", first.drink.name)
        assertEquals("拿铁标准", first.profile.name)
        assertEquals(830, first.profile.grind)
        assertEquals(1200, first.profile.motor)
        assertEquals(88, first.profile.feed)
        assertEquals(18.0, first.profile.doseGrams)
        assertEquals("CRYSTAL-E57C", first.grinder.name)
        assertTrue(first.grinder.isDefault)
        assertEquals(first.grinder.id, first.profile.grinderId)
        assertEquals(1, repo.getDrinks().size)
        assertEquals(1, repo.getProfiles().size)
        assertEquals(1, repo.getGrinders().size)
    }

    private fun solidJpeg(width: Int, height: Int): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private suspend fun assertDomainError(expected: DomainError, block: suspend () -> Unit) {
        try {
            block()
            throw AssertionError("Expected DomainValidationException($expected)")
        } catch (e: DomainValidationException) {
            assertEquals(expected, e.error)
        }
    }
}
