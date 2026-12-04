package com.gymnote.app.ui

import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.R
import java.io.File

val LocalOptions = compositionLocalOf<Map<String, String>> { emptyMap() }

internal object GymDesign {
    const val defaultAccent = "#A3FF12"
    val titleHeight = 48.dp
    val titleInset = 8.dp
    val titleSize = 19.sp
    val primaryButtonHeight = 44.dp
    val primaryButtonCorner = 7.dp
    val primaryButtonHorizontalPadding = 9.dp
    val primaryButtonVerticalPadding = 6.dp
    val rowInset = 16.dp
    val rowVerticalPadding = 11.dp
}

internal fun accentFromRgb(value: String): String? {
    val channels = value.split(',').map { it.trim().toIntOrNull()?.takeIf { channel -> channel in 0..255 } }
    if (channels.size != 3 || channels.any { it == null }) return null
    return channels.joinToString(prefix = "#", separator = "") {
        requireNotNull(it).toString(16).padStart(2, '0')
    }.uppercase(java.util.Locale.ROOT)
}

@Composable
fun GymTheme(options: Map<String, String>, content: @Composable () -> Unit) {
    val dark = when (options["theme"]) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val accent = remember(options["accent"]) {
        runCatching { Color(android.graphics.Color.parseColor(options["accent"] ?: GymDesign.defaultAccent)) }
            .getOrDefault(Color(0xffa3ff12))
    }
    val primary = if (!dark && accent.luminance() > .18f)
        Color(accent.red * .39f, accent.green * .39f, accent.blue * .39f) else accent
    val ink = if (primary.luminance() > .18f) Color.Black else Color.White
    val scheme = if (dark) darkColorScheme(primary = primary, onPrimary = ink, secondary = primary,
        background = Color(0xff121212), surface = Color(0xff121212), surfaceContainer = Color(0xff202020),
        surfaceVariant = Color(0xff272727), onSurfaceVariant = Color(0xffbbbbbb))
    else lightColorScheme(primary = primary, onPrimary = ink, secondary = primary,
        background = Color(0xfffafafa), surface = Color(0xfffafafa), surfaceVariant = Color(0xffeeeeea))
    val context = LocalContext.current
    val family = remember(options["font"], options["fontPath"]) {
        when (options["font"]) {
            "system" -> FontFamily.Default
            "noto" -> FontFamily(Typeface.create("sans-serif", Typeface.NORMAL))
            "custom" -> runCatching {
                val dir = File(context.filesDir, "attachments").canonicalFile
                val file = File(dir, options["fontPath"].orEmpty()).canonicalFile
                require(file.parentFile == dir && file.isFile)
                FontFamily(Typeface.createFromFile(file))
            }.getOrElse { FontFamily(Font(R.font.pretendard_variable)) }
            else -> FontFamily(Font(R.font.pretendard_variable, FontWeight.Normal))
        }
    }
    val boost = options["bold"] == "true"
    fun type(size: Int, weight: FontWeight, line: Int) = TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = if (boost && weight.weight < 600) FontWeight.SemiBold else weight,
        fontFeatureSettings = "tnum"
    )
    val typography = Typography(
        headlineLarge=type(28, FontWeight.Bold,36), headlineMedium=type(24,FontWeight.Bold,32),
        headlineSmall=type(22,FontWeight.Bold,30), titleLarge=type(20,FontWeight.Bold,28),
        titleMedium=type(16,FontWeight.SemiBold,24), titleSmall=type(14,FontWeight.SemiBold,20),
        bodyLarge=type(16,FontWeight.Medium,24), bodyMedium=type(14,FontWeight.Normal,20),
        bodySmall=type(12,FontWeight.Normal,18), labelLarge=type(14,FontWeight.Medium,20),
        labelMedium=type(12,FontWeight.Medium,16), labelSmall=type(11,FontWeight.Medium,16))
    val current = LocalDensity.current
    val scale = options["fontScale"]?.toFloatOrNull()?.coerceIn(.85f, 1.4f) ?: 1f
    CompositionLocalProvider(LocalOptions provides options,
        LocalDensity provides Density(current.density, current.fontScale * scale)) {
        GymLanguage(options["language"]) {
            MaterialTheme(colorScheme = scheme, typography = typography, content = content)
        }
    }
}
