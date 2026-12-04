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
import com.gymnote.app.R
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

// Persist the existing option IDs and translate only their presentation.
@Composable
internal fun optionLabel(value: String): String = when (value) {
    "종합" -> gymString(R.string.summary_tab)
    "종목별" -> gymString(R.string.by_exercise)
    "근육별" -> gymString(R.string.by_muscle)
    "차트" -> gymString(R.string.chart)
    "표" -> gymString(R.string.table)
    "카드" -> gymString(R.string.cards)
    "전체" -> gymString(R.string.all)
    "좋아하는" -> gymString(R.string.favorites)
    "자주하는" -> gymString(R.string.frequent)
    "최근" -> gymString(R.string.recent_short)
    "커스텀" -> gymString(R.string.custom)
    "모든 근육" -> gymString(R.string.all_muscles)
    "모든 장비" -> gymString(R.string.all_equipment)
    "주동근" -> gymString(R.string.primary_muscles)
    "보조근" -> gymString(R.string.secondary_muscles)
    "지난 주" -> gymString(R.string.last_week)
    "이번 달" -> gymString(R.string.this_month)
    "지난 달" -> gymString(R.string.last_month)
    "직접 지정" -> gymString(R.string.custom_range)
    "체중 기준" -> gymString(R.string.body_mass_method)
    "제지방량 기준" -> gymString(R.string.lean_mass_method)
    "직접 비율" -> gymString(R.string.manual_ratio)
    "측정 BMR" -> gymString(R.string.measured_bmr_short)
    "주간 운동 횟수" -> gymString(R.string.weekly_workouts_goal)
    "운동 시간 (분)" -> gymString(R.string.duration_goal)
    "종목 중량" -> gymString(R.string.exercise_weight_goal)
    "체중 이하" -> gymString(R.string.under_body_weight_goal)
    "체지방률 이하" -> gymString(R.string.under_fat_goal)
    "골격근량 이상" -> gymString(R.string.over_muscle_goal)
    "사용자 지정" -> gymString(R.string.custom_goal)
    "최고기록" -> gymString(R.string.personal_records)
    "이번 주" -> gymString(R.string.weekly)
    "남성" -> gymString(R.string.male)
    "여성" -> gymString(R.string.female)
    "최근 7일" -> gymString(R.string.last_7_days)
    "최근 30일" -> gymString(R.string.last_30_days)
    "최근 90일" -> gymString(R.string.last_90_days)
    "6개월" -> gymString(R.string.last_6_months)
    "1년" -> gymString(R.string.last_year)
    else -> value
}
