package com.gymnote.app.ui

import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

internal fun gymLocale(language: String?): Locale = if (language == "en") Locale.ENGLISH else Locale.KOREAN

private val LocalGymResources = staticCompositionLocalOf<Resources?> { null }

@Composable
internal fun GymLanguage(language: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configured = LocalConfiguration.current
    val locale = gymLocale(language)
    val resources = remember(context, configured, locale) {
        context.createConfigurationContext(Configuration(configured).apply { setLocale(locale) }).resources
    }
    CompositionLocalProvider(LocalGymResources provides resources, content = content)
}

@Composable
internal fun gymString(@StringRes id: Int, vararg arguments: Any): String {
    val resources = LocalGymResources.current ?: LocalContext.current.resources
    return if (arguments.isEmpty()) resources.getString(id) else resources.getString(id, *arguments)
}
