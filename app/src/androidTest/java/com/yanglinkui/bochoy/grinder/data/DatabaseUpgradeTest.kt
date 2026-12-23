package com.yanglinkui.bochoy.grinder.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yanglinkui.bochoy.grinder.data.local.BochoyDatabase
import com.yanglinkui.bochoy.grinder.data.photo.PhotoStore
import com.yanglinkui.bochoy.grinder.data.preferences.AppLanguage
import com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences
import com.yanglinkui.bochoy.grinder.data.preferences.create
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseUpgradeTest {
    private lateinit var context: Context
    private lateinit var photoRoot: File
    private var database: BochoyDatabase? = null

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(BochoyDatabase.DATABASE_NAME)
        photoRoot = Files.createTempDirectory("bochoy-upgrade-photos").toFile()
    }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(BochoyDatabase.DATABASE_NAME)
        photoRoot.deleteRecursively()
    }

    @Test
    fun v1UpgradeClearsPhotosAndOnlyFirstPairingPreferenceExactlyOnce() = runTest {
        context.openOrCreateDatabase(BochoyDatabase.DATABASE_NAME, Context.MODE_PRIVATE, null).use { legacy ->
            legacy.execSQL("CREATE TABLE legacy_business_rows (id INTEGER PRIMARY KEY)")
            legacy.execSQL("INSERT INTO legacy_business_rows VALUES (1)")
            legacy.version = 1
        }
        val photoStore = PhotoStore(photoRoot)
        val beanDirectory = photoStore.kindDirectory(PhotoStore.PhotoKind.Bean).apply { mkdirs() }
        val drinkDirectory = photoStore.kindDirectory(PhotoStore.PhotoKind.Drink).apply { mkdirs() }
        File(beanDirectory, "bean.jpg").writeBytes(byteArrayOf(1))
        File(drinkDirectory, "drink.jpg").writeBytes(byteArrayOf(2))
        val unrelated = File(photoRoot, "unrelated.txt").apply { writeText("keep") }

        val preferences = AppPreferences.create(context)
        preferences.setOnboardingResolved(true)
        preferences.setLanguage(AppLanguage.en)
        preferences.acknowledgeSafetyUse()
        var destructiveCalls = 0
        database = openDatabase(preferences, photoStore) { destructiveCalls++ }

        assertEquals(1, destructiveCalls)
        assertEquals(0, database!!.grinderDao().count())
        assertFalse(beanDirectory.exists())
        assertFalse(drinkDirectory.exists())
        assertTrue(unrelated.isFile)
        assertFalse(preferences.onboardingResolved.first())
        assertEquals(AppLanguage.en, preferences.language.first())
        assertEquals(AppPreferences.CURRENT_SAFETY_VERSION, preferences.safetyAcknowledgedVersion.first())

        database!!.close()
        preferences.setOnboardingResolved(true)
        database = openDatabase(preferences, photoStore) { destructiveCalls++ }
        assertEquals(1, destructiveCalls)
        assertTrue(preferences.onboardingResolved.first())
    }

    @Test
    fun freshV2InstallAndOrdinaryReopenNeverInvokeDestructiveCleanup() = runTest {
        var destructiveCalls = 0
        val preferences = AppPreferences.create(context)
        preferences.setOnboardingResolved(true)
        val photoStore = PhotoStore(photoRoot)
        database = openDatabase(preferences, photoStore) { destructiveCalls++ }
        assertEquals(0, destructiveCalls)
        assertEquals(2, database!!.openHelper.readableDatabase.version)

        database!!.close()
        database = openDatabase(preferences, photoStore) { destructiveCalls++ }
        assertEquals(0, destructiveCalls)
        assertTrue(preferences.onboardingResolved.first())
    }

    private suspend fun openDatabase(
        preferences: AppPreferences,
        photoStore: PhotoStore,
        onDestructive: () -> Unit,
    ): BochoyDatabase = BochoyDatabase.create(
        context = context,
        onDestructiveUpgrade = {
            onDestructive()
            photoStore.deleteAllForDestructiveUpgrade()
            runBlocking { preferences.resetFirstPairingForDestructiveUpgrade() }
        },
    ).also { it.openHelper.writableDatabase }
}
