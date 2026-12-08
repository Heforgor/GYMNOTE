package com.gymnote.app.ui

import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import android.util.Base64InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

private val deepCharcoalPopup = Color(0xFF191B1A)

@Composable
internal fun popupBackground(lightColor: Color): Color =
    if (MaterialTheme.colorScheme.background.luminance() < .5f) deepCharcoalPopup else lightColor

// IDE에서 관리하는 텍스트 에셋을 한 번만 TTF로 복원하고 오프라인에서 재사용한다.
@Synchronized
private fun packagedJua(context: Context): FontFamily? = runCatching {
    val font = File(context.codeCacheDir, "jua-regular-v1.ttf")
    if (!font.isFile) {
        val atomic = AtomicFile(font)
        val output = atomic.startWrite()
        try {
            repeat(8) { index ->
                context.assets.open("typography/jua-$index.b64").use { input ->
                    Base64InputStream(input, Base64.DEFAULT).use { it.copyTo(output) }
                }
            }
            atomic.finishWrite(output)
        } catch (error: Exception) {
            atomic.failWrite(output)
            throw error
        }
    }
    FontFamily(Typeface.createFromFile(font))
}.getOrNull()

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

    // 메뉴 시안의 화면 폭에 맞춘 공통 여백과 카드 비율
    val menuInset = 13.dp
    val menuGap = 14.dp
    val menuTitleGap = 5.dp
    val menuCorner = 15.dp
    val menuHeaderHeight = 54.dp
    val menuRowHeight = 48.dp
    val menuProfileHeight = 69.dp
    val menuTouch = 48.dp
    val menuIcon = 23.dp
    val menuChevron = 18.dp
    val menuIconGap = 10.dp
    val menuAvatar = 43.dp
    val menuTitle = 25.sp
    val menuSection = 16.sp
    val menuLabel = 17.sp
    val menuDescription = 14.sp
    val menuDarkCard = Color(0xFF1D1D1D)
    val menuDivider = Color(0xFF343434)
    val menuAvatarBackground = Color(0xFF2D2D2D)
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
        surfaceContainerLow = Color(0xff191919), surfaceContainerHigh = deepCharcoalPopup,
        surfaceContainerHighest = Color(0xff303030), surfaceTint = Color.Transparent,
        primaryContainer = Color(0xff2b381c), onPrimaryContainer = Color(0xffd9f6b6),
        surfaceVariant = Color(0xff272727), onSurfaceVariant = Color(0xffbbbbbb))
    else lightColorScheme(primary = primary, onPrimary = ink, secondary = primary,
        background = Color(0xfffafafa), surface = Color(0xfffafafa),
        surfaceContainer = Color(0xffefefed), surfaceContainerLow = Color(0xfff5f5f3),
        surfaceContainerHigh = Color(0xffe8e8e6), surfaceContainerHighest = Color(0xffe1e1df),
        surfaceTint = Color.Transparent, surfaceVariant = Color(0xffeeeeea))
    val context = LocalContext.current
    val appContext = context.applicationContext
    var jua by remember(appContext) { mutableStateOf<FontFamily?>(null) }
    LaunchedEffect(appContext) {
        jua = withContext(Dispatchers.IO) { packagedJua(appContext) }
    }
    val family = remember(options["font"], options["fontPath"], jua) {
        when (options["font"]) {
            "system" -> FontFamily.Default
            "noto" -> FontFamily(Typeface.create("sans-serif", Typeface.NORMAL))
            "custom" -> runCatching {
                val dir = File(context.filesDir, "attachments").canonicalFile
                val file = File(dir, options["fontPath"].orEmpty()).canonicalFile
                require(file.parentFile == dir && file.isFile)
                FontFamily(Typeface.createFromFile(file))
            }.getOrElse { FontFamily(Font(R.font.pretendard_variable)) }
            "pretendard" -> FontFamily(Font(R.font.pretendard_variable, FontWeight.Normal))
            else -> jua ?: FontFamily(Font(R.font.pretendard_variable, FontWeight.Normal))
        }
    }
    val boost = options["bold"] == "true"
    fun type(size: Int, weight: FontWeight, line: Int) = TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = if (boost && weight.weight < 600) FontWeight.SemiBold
            else if (weight == FontWeight.Normal) FontWeight.Medium else weight,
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
