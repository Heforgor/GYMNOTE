package com.gymnote.app.ui

import android.content.Context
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

internal fun gymResources(
    context: Context, language: String?, configuration: Configuration = context.resources.configuration
): Resources = context.createConfigurationContext(Configuration(configuration).apply { setLocale(gymLocale(language)) }).resources

private val LocalGymResources = staticCompositionLocalOf<Resources?> { null }

@Composable
internal fun GymLanguage(language: String?, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configured = LocalConfiguration.current
    val resources = remember(context, configured, language) {
        gymResources(context, language, configured)
    }
    CompositionLocalProvider(LocalGymResources provides resources, content = content)
}

@Composable
internal fun currentGymResources(): Resources = LocalGymResources.current ?: LocalContext.current.resources

@Composable
internal fun gymString(@StringRes id: Int, vararg arguments: Any): String {
    val resources = currentGymResources()
    return if (arguments.isEmpty()) resources.getString(id) else resources.getString(id, *arguments)
}

// Persist the existing option IDs and translate only their presentation.
@Composable
internal fun optionLabel(value: String): String = optionLabelResource(value)?.let { gymString(it) } ?: value

@StringRes
internal fun optionLabelResource(value: String): Int? = when (value) {
    "종합" -> R.string.summary_tab
    "종목별" -> R.string.by_exercise
    "근육별" -> R.string.by_muscle
    "차트" -> R.string.chart
    "표" -> R.string.table
    "카드" -> R.string.cards
    "전체" -> R.string.all
    "좋아하는" -> R.string.favorites
    "자주하는" -> R.string.frequent
    "최근" -> R.string.recent_short
    "커스텀" -> R.string.custom
    "모든 근육" -> R.string.all_muscles
    "모든 장비" -> R.string.all_equipment
    "스트레칭" -> R.string.catalog_stretching
    "승모" -> R.string.catalog_traps_short
    "주동근" -> R.string.primary_muscles
    "보조근" -> R.string.secondary_muscles
    "지난 주" -> R.string.last_week
    "이번 달" -> R.string.this_month
    "지난 달" -> R.string.last_month
    "직접 지정" -> R.string.custom_range
    "체중 기준" -> R.string.body_mass_method
    "제지방량 기준" -> R.string.lean_mass_method
    "직접 비율" -> R.string.manual_ratio
    "측정 BMR" -> R.string.measured_bmr_short
    "주간 운동 횟수" -> R.string.weekly_workouts_goal
    "운동 시간 (분)" -> R.string.duration_goal
    "종목 중량" -> R.string.exercise_weight_goal
    "체중 이하" -> R.string.under_body_weight_goal
    "체지방률 이하" -> R.string.under_fat_goal
    "골격근량 이상" -> R.string.over_muscle_goal
    "사용자 지정" -> R.string.custom_goal
    "최고기록" -> R.string.personal_records
    "이번 주" -> R.string.weekly
    "남성" -> R.string.male
    "여성" -> R.string.female
    "최근 7일" -> R.string.last_7_days
    "최근 30일" -> R.string.last_30_days
    "최근 90일" -> R.string.last_90_days
    "6개월" -> R.string.last_6_months
    "1년" -> R.string.last_year
    "가슴" -> R.string.muscle_chest
    "등" -> R.string.muscle_back
    "어깨" -> R.string.muscle_shoulders
    "삼두" -> R.string.muscle_triceps
    "이두" -> R.string.muscle_biceps
    "전완" -> R.string.muscle_forearms
    "복근" -> R.string.muscle_abs
    "허리" -> R.string.muscle_lower_back
    "대퇴사두" -> R.string.muscle_quads
    "둔근" -> R.string.muscle_glutes
    "햄스트링" -> R.string.muscle_hamstrings
    "내전근" -> R.string.muscle_adductors
    "종아리" -> R.string.muscle_calves
    "바벨" -> R.string.equipment_barbell
    "덤벨" -> R.string.equipment_dumbbell
    "케이블" -> R.string.equipment_cable
    "머신" -> R.string.equipment_machine
    "맨몸" -> R.string.equipment_bodyweight
    "케틀벨" -> R.string.equipment_kettlebell
    "스미스머신" -> R.string.equipment_smith
    "근력" -> R.string.category_strength
    "기타" -> R.string.equipment_other
    "기존 종목" -> R.string.catalog_legacy
    "시범 없음" -> R.string.exercise_media_unmatched
    "모든 분류" -> R.string.catalog_all_categories
    "유산소" -> R.string.catalog_cardio
    "목" -> R.string.catalog_category_neck
    "상완" -> R.string.catalog_category_upper_arms
    "허벅지·엉덩이" -> R.string.catalog_category_upper_legs
    "복부·허리" -> R.string.catalog_category_waist
    "보조 머신" -> R.string.catalog_gear_assisted
    "밴드" -> R.string.catalog_gear_band
    "보수볼" -> R.string.catalog_gear_bosu
    "일립티컬" -> R.string.catalog_gear_elliptical
    "EZ바" -> R.string.catalog_gear_ez_bar
    "해머" -> R.string.catalog_gear_hammer
    "메디신볼" -> R.string.catalog_gear_medicine_ball
    "올림픽 바벨" -> R.string.catalog_gear_olympic_bar
    "저항 밴드" -> R.string.catalog_gear_resistance_band
    "폼롤러" -> R.string.catalog_gear_roller
    "로프" -> R.string.catalog_gear_rope
    "스키에르그" -> R.string.catalog_gear_skierg
    "슬레드 머신" -> R.string.catalog_gear_sled
    "짐볼" -> R.string.catalog_gear_stability_ball
    "실내 사이클" -> R.string.catalog_gear_bike
    "스텝밀" -> R.string.catalog_gear_stepmill
    "타이어" -> R.string.catalog_gear_tire
    "트랩바" -> R.string.catalog_gear_trap_bar
    "상체 에르고미터" -> R.string.catalog_gear_arm_ergometer
    "중량" -> R.string.catalog_gear_weighted
    "복근 롤러" -> R.string.catalog_gear_ab_roller
    "외전근" -> R.string.catalog_muscle_abductors
    "발목 안정근" -> R.string.catalog_muscle_ankle_stabilizers
    "발목" -> R.string.catalog_muscle_ankles
    "상완근" -> R.string.catalog_muscle_brachialis
    "심폐" -> R.string.catalog_muscle_cardiovascular
    "코어" -> R.string.catalog_muscle_core
    "발" -> R.string.catalog_muscle_feet
    "악력 근육" -> R.string.catalog_muscle_grip
    "서혜부" -> R.string.catalog_muscle_groin
    "손" -> R.string.catalog_muscle_hands
    "고관절 굴곡근" -> R.string.catalog_muscle_hip_flexors
    "허벅지 안쪽" -> R.string.catalog_muscle_inner_thighs
    "광배근" -> R.string.catalog_muscle_lats
    "견갑거근" -> R.string.catalog_muscle_levator
    "하복부" -> R.string.catalog_muscle_lower_abs
    "복사근" -> R.string.catalog_muscle_obliques
    "후면 삼각근" -> R.string.catalog_muscle_rear_delts
    "능형근" -> R.string.catalog_muscle_rhomboids
    "회전근개" -> R.string.catalog_muscle_rotator_cuff
    "전거근" -> R.string.catalog_muscle_serratus
    "전경골근" -> R.string.catalog_muscle_shins
    "가자미근" -> R.string.catalog_muscle_soleus
    "척추" -> R.string.catalog_muscle_spine
    "흉쇄유돌근" -> R.string.catalog_muscle_scm
    "승모근" -> R.string.catalog_muscle_traps
    "등 상부" -> R.string.catalog_muscle_upper_back
    "가슴 상부" -> R.string.catalog_muscle_upper_chest
    "손목 신전근" -> R.string.catalog_muscle_wrist_extensors
    "손목 굴곡근" -> R.string.catalog_muscle_wrist_flexors
    "손목" -> R.string.catalog_muscle_wrists
    "일반" -> R.string.training_type_normal
    "웜업" -> R.string.training_type_warmup
    "컴파운드" -> R.string.training_type_compound
    "슈퍼" -> R.string.training_type_superset
    "트라이" -> R.string.training_type_triset
    "드랍" -> R.string.training_type_drop
    "암랩" -> R.string.training_type_amrap
    "실패" -> R.string.training_type_failure
    "보조" -> R.string.training_type_assisted
    "뉴트럴" -> R.string.training_type_neutral
    "노멀" -> R.string.training_type_standard
    "오버핸드" -> R.string.training_type_overhand
    "언더핸드" -> R.string.training_type_underhand
    "와이드" -> R.string.training_type_wide
    "클로즈" -> R.string.training_type_close
    "얼터네이트" -> R.string.training_type_alternate
    else -> null
}
