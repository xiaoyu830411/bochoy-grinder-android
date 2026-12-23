package com.yanglinkui.bochoy.grinder.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.yanglinkui.bochoy.grinder.data.preferences.AppLanguage
import com.yanglinkui.bochoy.grinder.data.preferences.AppPreferences
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppPreferencesTest {

    private lateinit var tempDir: File
    private lateinit var storeFile: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("bochoy-prefs-test").toFile()
        storeFile = File(tempDir, "test.preferences_pb")
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createPreferences() = AppPreferences(
        PreferenceDataStoreFactory.create(produceFile = { storeFile }),
    )

    @Test
    fun `defaults match frozen product rules`() = runTest {
        val prefs = createPreferences()
        assertFalse(prefs.appControlDisabled.first())
        assertTrue(prefs.recordingEnabled.first())
        assertEquals(AppLanguage.system, prefs.language.first())
        assertEquals(0, prefs.safetyAcknowledgedVersion.first())
        assertFalse(prefs.onboardingResolved.first())
        assertEquals(
            com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot(),
            prefs.snapshot.first(),
        )
    }

    @Test
    fun `setters persist across instances and expose flows`() = runTest {
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined,
        )
        val prefs = AppPreferences(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { storeFile }),
        )
        prefs.setAppControlDisabled(true)
        prefs.setRecordingEnabled(false)
        prefs.setLanguage(AppLanguage.zhHans)
        prefs.acknowledgeSafetyUse()
        prefs.setOnboardingResolved(true)
        scope.cancel()

        val reloaded = createPreferences()
        assertTrue(reloaded.appControlDisabled.first())
        assertFalse(reloaded.recordingEnabled.first())
        assertEquals(AppLanguage.zhHans, reloaded.language.first())
        assertEquals(1, reloaded.safetyAcknowledgedVersion.first())
        assertTrue(reloaded.onboardingResolved.first())
    }

    @Test
    fun `language supports system en and zhHans with safe fallback`() = runTest {
        val prefs = createPreferences()
        for (language in AppLanguage.entries) {
            prefs.setLanguage(language)
            assertEquals(language, prefs.language.first())
        }
        assertEquals(AppLanguage.system, AppLanguage.fromRawValue("unknown"))
        assertEquals(AppLanguage.system, AppLanguage.fromRawValue(null))
    }

    @Test
    fun `versioned safety and onboarding gates only apply to real mode`() {
        assertFalse(AppPreferences.shouldShowSafetyPrompt(isRealMode = false, acknowledgedVersion = 0))
        assertTrue(AppPreferences.shouldShowSafetyPrompt(isRealMode = true, acknowledgedVersion = 0))
        assertFalse(AppPreferences.shouldShowSafetyPrompt(isRealMode = true, acknowledgedVersion = 1))

        assertTrue(
            AppPreferences.shouldShowOnboarding(
                isRealMode = true, pairedCount = 0, onboardingResolved = false,
            ),
        )
        assertFalse(
            AppPreferences.shouldShowOnboarding(
                isRealMode = true, pairedCount = 1, onboardingResolved = false,
            ),
        )
        assertFalse(
            AppPreferences.shouldShowOnboarding(
                isRealMode = true, pairedCount = 0, onboardingResolved = true,
            ),
        )
        assertFalse(
            AppPreferences.shouldShowOnboarding(
                isRealMode = false, pairedCount = 0, onboardingResolved = false,
            ),
        )
    }
}
