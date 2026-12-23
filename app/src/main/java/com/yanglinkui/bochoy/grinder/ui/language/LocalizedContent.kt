package com.yanglinkui.bochoy.grinder.ui.language

import android.content.res.Configuration
import android.os.LocaleList
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.yanglinkui.bochoy.grinder.data.preferences.AppLanguage
import java.util.Locale

/** Replaces configuration in composition so stringResource updates immediately without recreating the activity. */
@Composable
fun LocalizedContent(language: AppLanguage, content: @Composable () -> Unit) {
    val baseConfiguration = LocalConfiguration.current
    val context = LocalContext.current
    val activityResultRegistryOwner = LocalActivityResultRegistryOwner.current
    val locale = when (language) {
        AppLanguage.en -> Locale.ENGLISH
        AppLanguage.zhHans -> Locale.SIMPLIFIED_CHINESE
        AppLanguage.system -> baseConfiguration.locales.get(0) ?: Locale.ENGLISH
    }
    val localizedConfiguration = remember(baseConfiguration, language) {
        Configuration(baseConfiguration).apply {
            setLocales(LocaleList(locale))
            setLayoutDirection(locale)
        }
    }
    val localizedContext = remember(context, localizedConfiguration) {
        context.createConfigurationContext(localizedConfiguration)
    }
    DisposableEffect(locale) {
        val previous = Locale.getDefault()
        Locale.setDefault(locale)
        onDispose { Locale.setDefault(previous) }
    }
    CompositionLocalProvider(
        LocalConfiguration provides localizedConfiguration,
        LocalContext provides localizedContext,
    ) {
        // A configuration context does not wrap the host Activity needed by permission/photo launchers.
        if (activityResultRegistryOwner != null) {
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides activityResultRegistryOwner,
                content = content,
            )
        } else {
            content()
        }
    }
}
