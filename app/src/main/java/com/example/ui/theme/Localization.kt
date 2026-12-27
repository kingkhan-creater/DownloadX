package com.example.ui.theme

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.domain.model.LanguagePreference
import java.util.Locale

val LocalLocalizedContext = staticCompositionLocalOf<Context> {
    error("LocalLocalizedContext not provided")
}

val LocalLanguagePreference = staticCompositionLocalOf { LanguagePreference.ENGLISH }

@Composable
fun ProvideAppLanguage(
    preference: LanguagePreference,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val localizedContext = remember(baseContext, baseConfig, preference) {
        val locale = when (preference) {
            LanguagePreference.ENGLISH -> Locale.ENGLISH
            LanguagePreference.ROMAN_URDU -> Locale("ur")
            LanguagePreference.SYSTEM -> Locale.getDefault()
        }
        val config = Configuration(baseConfig)
        config.setLocale(locale)
        config.setLayoutDirection(Locale.ENGLISH) // Roman Urdu uses Latin script (LTR)
        baseContext.createConfigurationContext(config)
    }
    CompositionLocalProvider(
        LocalLocalizedContext provides localizedContext,
        LocalLanguagePreference provides preference,
        content = content
    )
}

@Composable
@ReadOnlyComposable
fun appString(@StringRes id: Int): String = LocalLocalizedContext.current.getString(id)
