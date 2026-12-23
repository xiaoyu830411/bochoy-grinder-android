package com.yanglinkui.bochoy.grinder.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

private const val DATASTORE_NAME = "bochoy_grinder_preferences"

/** Process-wide singleton DataStore; construct [AppPreferences] with this in app wiring. */
val Context.appPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = DATASTORE_NAME,
)

fun AppPreferences.Companion.create(context: Context): AppPreferences =
    AppPreferences(context.applicationContext.appPreferencesDataStore)
