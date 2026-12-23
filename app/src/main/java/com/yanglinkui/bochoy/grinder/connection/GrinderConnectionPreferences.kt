package com.yanglinkui.bochoy.grinder.connection

import com.yanglinkui.bochoy.grinder.data.preferences.PreferencesSnapshot
import kotlinx.coroutines.flow.Flow

/** Live preference values consulted by device coordinators without owning preference writes. */
interface GrinderConnectionPreferences {
    val snapshot: Flow<PreferencesSnapshot>
}
