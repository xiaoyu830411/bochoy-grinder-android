package com.yanglinkui.bochoy.grinder.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.yanglinkui.bochoy.grinder.connection.GrinderConnectionPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** App language preference; [system] follows the device locale (non-Chinese falls back to English). */
enum class AppLanguage(val rawValue: String) {
    system("system"),
    en("en"),
    zhHans("zhHans"),
    ;

    companion object {
        fun fromRawValue(raw: String?): AppLanguage =
            entries.firstOrNull { it.rawValue == raw } ?: system
    }
}

data class PreferencesSnapshot(
    val appControlDisabled: Boolean = false,
    val recordingEnabled: Boolean = true,
    val language: AppLanguage = AppLanguage.system,
    val safetyAcknowledgedVersion: Int = 0,
    val onboardingResolved: Boolean = false,
)

/**
 * Typed DataStore preferences facade. Defaults match frozen product behavior:
 * - [appControlDisabled] = false
 * - [recordingEnabled] = true
 * - [language] = [AppLanguage.system]
 * - [safetyAcknowledgedVersion] = 0 ([CURRENT_SAFETY_VERSION] = 1)
 * - [onboardingResolved] = false
 */
class AppPreferences(private val dataStore: DataStore<Preferences>) : GrinderConnectionPreferences {

    val appControlDisabled: Flow<Boolean> =
        dataStore.data.map { it[Keys.APP_CONTROL_DISABLED] ?: false }

    val recordingEnabled: Flow<Boolean> =
        dataStore.data.map { it[Keys.RECORDING_ENABLED] ?: true }

    val language: Flow<AppLanguage> =
        dataStore.data.map { AppLanguage.fromRawValue(it[Keys.LANGUAGE]) }

    val safetyAcknowledgedVersion: Flow<Int> =
        dataStore.data.map { it[Keys.SAFETY_ACKNOWLEDGED_VERSION] ?: 0 }

    val onboardingResolved: Flow<Boolean> =
        dataStore.data.map { it[Keys.ONBOARDING_RESOLVED] ?: false }

    override val snapshot: Flow<PreferencesSnapshot> = dataStore.data.map { prefs ->
        PreferencesSnapshot(
            appControlDisabled = prefs[Keys.APP_CONTROL_DISABLED] ?: false,
            recordingEnabled = prefs[Keys.RECORDING_ENABLED] ?: true,
            language = AppLanguage.fromRawValue(prefs[Keys.LANGUAGE]),
            safetyAcknowledgedVersion = prefs[Keys.SAFETY_ACKNOWLEDGED_VERSION] ?: 0,
            onboardingResolved = prefs[Keys.ONBOARDING_RESOLVED] ?: false,
        )
    }

    suspend fun setAppControlDisabled(disabled: Boolean) {
        dataStore.edit { it[Keys.APP_CONTROL_DISABLED] = disabled }
    }

    suspend fun setRecordingEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.RECORDING_ENABLED] = enabled }
    }

    suspend fun setLanguage(language: AppLanguage) {
        dataStore.edit { it[Keys.LANGUAGE] = language.rawValue }
    }

    suspend fun setSafetyAcknowledgedVersion(version: Int) {
        require(version >= 0) { "version must be >= 0" }
        dataStore.edit { it[Keys.SAFETY_ACKNOWLEDGED_VERSION] = version }
    }

    suspend fun acknowledgeSafetyUse() {
        setSafetyAcknowledgedVersion(CURRENT_SAFETY_VERSION)
    }

    suspend fun setOnboardingResolved(resolved: Boolean = true) {
        dataStore.edit { it[Keys.ONBOARDING_RESOLVED] = resolved }
    }

    /** Resets only first-pairing onboarding after an incompatible business schema upgrade. */
    suspend fun resetFirstPairingForDestructiveUpgrade() {
        setOnboardingResolved(false)
    }

    companion object {
        const val CURRENT_SAFETY_VERSION = 1

        fun shouldShowSafetyPrompt(isRealMode: Boolean, acknowledgedVersion: Int): Boolean =
            isRealMode && acknowledgedVersion < CURRENT_SAFETY_VERSION

        fun shouldShowOnboarding(
            isRealMode: Boolean,
            pairedCount: Int,
            onboardingResolved: Boolean,
        ): Boolean = isRealMode && pairedCount == 0 && !onboardingResolved
    }

    private object Keys {
        val APP_CONTROL_DISABLED = booleanPreferencesKey("grinderControl.appControlDisabled")
        val RECORDING_ENABLED = booleanPreferencesKey("grinderControl.recordingEnabled")
        val LANGUAGE = stringPreferencesKey("appLanguage.selection")
        val SAFETY_ACKNOWLEDGED_VERSION = intPreferencesKey("safetyUse.acknowledgedVersion")
        val ONBOARDING_RESOLVED = booleanPreferencesKey("firstPairingOnboarding.resolved")
    }
}
