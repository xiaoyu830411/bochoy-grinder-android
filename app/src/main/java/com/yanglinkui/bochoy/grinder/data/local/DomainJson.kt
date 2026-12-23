package com.yanglinkui.bochoy.grinder.data.local

import kotlinx.serialization.json.Json

/** Shared JSON configuration for Room list/step columns. Explicit `null` doses are preserved. */
val DomainJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}
