package com.gymnote.app.training

import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseVisualAsset
import com.gymnote.app.data.isCardio
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel

internal object CatalogDesign {
    // 검색창과 필터의 높이, 간격 및 세 가지 분류 색상
    val background = Color(0xFF111111)
    val search = Color(0xFF302F31)
    val muted = Color(0xFFA3A3A3)
    val accent get() = WorkoutDesign.accent
    val collection = Color(0xFFFF6262)
    val muscle = Color(0xFFF1C44A)
    val equipment = Color(0xFF58D689)
    val headerHeight = 56.dp
    val searchHeight = 44.dp
    val corner = 11.dp
    val touch = 48.dp
    val icon = 21.dp
    val stripHeight = 45.dp
    val stripPadding = 12.dp
    val controlGap = 8.dp
    val customHeight = 59.dp

    // 목록은 배경과 이어지도록 테두리 없이 표시한다.
    val rowHeight = 96.dp
    val thumbnail = 88.dp
    val thumbnailInset = 10.dp
    val textInset = 18.dp
    val subtitleGap = 3.dp
    val titleSize = 17.sp
    val subtitleSize = 14.sp
    val filterSize = 15.sp

    val collectionFilters = listOf("전체", "좋아하는", "자주하는", "최근", "커스텀")
    val muscleFilters = listOf("전체", "가슴", "등", "어깨", "삼두", "이두", "전완", "복근",
        "둔근", "햄스트링", "대퇴사두", "승모", "종아리", "내전근", "외전근")
    val equipmentFilters = listOf("전체", "맨몸", "유산소", "스트레칭", "덤벨", "바벨",
        "스미스머신", "밴드", "머신", "케이블")
}

private val pickerMuscleAliases = mapOf(
    "가슴" to setOf("가슴 상부", "흉근", "대흉근", "대흉근 하부"),
    "등" to setOf("광배근", "등 상부", "능형근", "척추", "허리", "척추기립근"),
    "어깨" to setOf("삼각근", "전면 삼각근", "측면 삼각근", "후면 삼각근", "회전근개"),
    "삼두" to setOf("삼두근", "상완삼두근"),
    "이두" to setOf("상완", "상완근", "이두근", "상완이두근"),
    "전완" to setOf("손", "손목", "악력 근육", "손목 신전근", "손목 굴곡근", "아래팔"),
    "복근" to setOf("코어", "하복부", "복사근", "복직근", "복횡근", "복부", "전거근"),
    "둔근" to setOf("엉덩이", "둔부", "중둔근", "대둔근"),
    "햄스트링" to setOf("대퇴이두", "대퇴이두근"),
    "대퇴사두" to setOf("대퇴사두근", "허벅지 앞쪽"),
    "내전근" to setOf("허벅지 안쪽", "서혜부"),
    "승모" to setOf("승모근", "견갑거근"),
    "종아리" to setOf("가자미근", "비복근", "전경골근")
)

internal fun Exercise.matchesPickerMuscle(filter: String, reviewedFocus: String? = null): Boolean =
    filter == "전체" || muscles(reviewedFocus?.takeUnless { custom } ?: primaryMuscle).any {
        it == filter || it in pickerMuscleAliases[filter].orEmpty()
    }

internal fun Exercise.matchesPickerEquipment(filter: String): Boolean = when (filter) {
    "전체" -> true
    "유산소" -> isCardio
    "스트레칭" -> category == filter || nameKo.contains(filter) || nameEn.contains("stretch", ignoreCase = true)
    "맨몸" -> equipment == filter || weightMode == "bodyweight"
    "바벨" -> equipment == filter || equipment in setOf("올림픽 바벨", "EZ바", "트랩바")
    "밴드" -> equipment.contains("밴드")
    "머신" -> equipment != "스미스머신" && (equipment.contains("머신") || equipment == "일립티컬")
    else -> equipment == filter
}

@Composable
internal fun CatalogSearchBar(query: String, change: (String) -> Unit, back: (() -> Unit)?, add: (() -> Unit)?) {
    val d = CatalogDesign
    Row(Modifier.fillMaxWidth().heightIn(min = d.headerHeight).padding(end = d.controlGap),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(onClick = back, modifier = Modifier.size(d.touch)) {
            CatalogMark("back", Color.White, gymString(R.string.back).removePrefix("‹ "))
        } else Spacer(Modifier.width(d.controlGap))
        CatalogSearchField(query, change, gymString(R.string.exercise_search),
            Modifier.weight(1f).testTag("exercise-query"))
        if (add != null) IconButton(onClick = add, modifier = Modifier.size(d.touch)) {
            CatalogMark("addBox", d.muted, gymString(R.string.add_custom_exercise))
        }
    }
}

@Composable
internal fun CatalogSearchField(query: String, change: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val d = CatalogDesign
    val searchStyle = MaterialTheme.typography.bodyLarge.copy(
        lineHeight = TextUnit.Unspecified, platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    BasicTextField(query, change, modifier
        .semantics { contentDescription = label },
        textStyle = searchStyle.copy(color = Color.White),
        cursorBrush = SolidColor(d.accent), singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorationBox = { editor ->
            Box(Modifier.fillMaxWidth().heightIn(min = d.searchHeight)
                .background(d.search, RoundedCornerShape(d.corner)).padding(horizontal = d.controlGap),
                contentAlignment = Alignment.Center) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CatalogMark("search", d.muted)
                    Spacer(Modifier.width(d.controlGap))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { editor() }
                }
            }
        })
}

@Composable
internal fun CatalogFilterStrip(values: List<String>, selected: String, accent: Color, choose: (String) -> Unit) {
    val d = CatalogDesign
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup()
        .padding(horizontal = d.controlGap), verticalAlignment = Alignment.CenterVertically) {
        for (value in values) {
            val active = value == selected
            val background by animateColorAsState(if (active) accent.copy(alpha = .11f) else Color.Transparent,
                tween(GymMotion.tab), label = "Filter background")
            val ink by animateColorAsState(if (active) accent else d.muted,
                tween(GymMotion.tab), label = "Filter color")
            Box(Modifier.heightIn(min = d.stripHeight).clip(CircleShape)
                .background(background)
                .selectable(active, role = Role.Tab) { choose(value) }.padding(horizontal = d.stripPadding),
                contentAlignment = Alignment.Center) {
                Text(optionLabel(value), color = ink,
                    fontSize = d.filterSize, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun CatalogPickerRow(
    row: Exercise, title: String, subtitle: String, count: Int, asset: ExerciseVisualAsset?,
    open: () -> Unit, favorite: () -> Unit, more: () -> Unit, favoriteEnabled: Boolean = true, sessionCount: Int? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val d = CatalogDesign
    Row(Modifier.fillMaxWidth().heightIn(min = d.rowHeight).clickable(onClick = open)
        .padding(start = d.thumbnailInset, end = d.controlGap), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(d.thumbnail)) {
            ZoomableExerciseThumbnail(row, title, asset, Modifier.size(d.thumbnail))
            if (trailing == null) IconButton(onClick = favorite, enabled = favoriteEnabled, modifier = Modifier.align(Alignment.TopStart).size(d.touch)
                .testTag("catalog-favorite:${row.id}")) {
                AnimatedContent(row.favorite, transitionSpec = {
                    ContentTransform(GymMotion.pulseIn(.88f), fadeOut(tween(GymMotion.pulse / 2)), sizeTransform = null)
                }, label = "Favorite") { favoriteState ->
                    CatalogMark(if (favoriteState) "heartFilled" else "heartOutline",
                        if (favoriteState) d.accent else d.muted,
                        gymString(if (favoriteState) R.string.favorite_remove else R.string.favorite_add))
                }
            }
        }
        Column(Modifier.weight(1f).padding(start = d.textInset)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f, fill = false), color = Color.White,
                    fontSize = d.titleSize, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (count > 0) {
                    Spacer(Modifier.width(d.subtitleGap))
                    Text(if (count == 1) "✓" else "✓ $count", color = d.accent, fontWeight = FontWeight.Bold)
                }
            }
            if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = d.subtitleGap),
                color = d.muted, fontSize = d.subtitleSize, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        sessionCount?.let {
            Text("$it ${gymString(R.string.stats_count_workouts)}", Modifier.padding(start = d.subtitleGap),
                color = d.muted, fontSize = d.subtitleSize)
        }
        if (trailing != null) trailing()
        else IconButton(onClick = more) { CatalogMark("more", d.muted, gymString(R.string.more)) }
    }
}

internal val GymHomeActionHeight = 58.dp
internal val GymHomeActionCorner = 16.dp

@Composable
internal fun CatalogSelectionBar(count: Int, top: () -> Unit, add: () -> Unit, reset: () -> Unit) {
    val shape = RoundedCornerShape(GymHomeActionCorner)
    val height = GymHomeActionHeight
    Row(Modifier.widthIn(max = height * 5.9f + 20.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val topLabel = gymString(R.string.scroll_to_top).removePrefix("↑ ")
        FilledIconButton(onClick = top, shape = shape, modifier = Modifier.size(height),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = CatalogDesign.accent)) {
            EntryMark("up", Color.Black, Modifier.size(23.dp).semantics { contentDescription = topLabel })
        }
        if (count > 0) {
            Button(onClick = add, modifier = Modifier.weight(1f).height(height), shape = shape,
                contentPadding = PaddingValues(horizontal = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) {
                EntryMark("plus", Color.Black, Modifier.size(23.dp))
                Spacer(Modifier.width(8.dp))
                Text(gymString(R.string.read_exercise_count, count).trimStart('＋', '+', ' '),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false), lineHeight = TextUnit.Unspecified),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            val label = gymString(R.string.catalog_clear_selection)
            FilledIconButton(onClick = reset, shape = shape, modifier = Modifier.size(height),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF806000))) {
                EntryMark("reset", Color.White, Modifier.size(36.dp).semantics { contentDescription = label })
            }
        }
    }
}

@Composable
internal fun CatalogMark(kind: String, color: Color, label: String? = null) {
    val modifier = if (label == null) Modifier else Modifier.semantics { contentDescription = label }
    Canvas(modifier.size(CatalogDesign.icon)) {
        val u = size.width / 24
        fun point(x: Float, y: Float) = Offset(x * u, y * u)
        fun line(x: Float, y: Float, x2: Float, y2: Float, ink: Color = color) =
            drawLine(ink, point(x, y), point(x2, y2), 2.2f * u, cap = StrokeCap.Round)
        fun plus(ink: Color) {
            line(7f, 12f, 17f, 12f, ink)
            line(12f, 7f, 12f, 17f, ink)
        }
        when (kind) {
            "back" -> {
                line(15f, 3f, 6f, 12f)
                line(6f, 12f, 15f, 21f)
            }
            "search" -> {
                drawCircle(color, 6f * u, point(10f, 10f), style = Stroke(2f * u))
                line(14.5f, 14.5f, 20f, 20f)
            }
            "addBox" -> {
                drawRoundRect(color, point(2f, 2f), Size(20f * u, 20f * u), CornerRadius(3f * u),
                    style = Stroke(2f * u))
                plus(color)
            }
            "plusCircle" -> {
                drawCircle(color)
                plus(Color.Black)
            }
            "more" -> for (x in listOf(5f, 12f, 19f)) drawCircle(color, 1.8f * u, point(x, 12f))
            else -> {
                val heart = Path().apply {
                    moveTo(12f * u, 21f * u)
                    cubicTo(-2f * u, 12f * u, 1f * u, 3f * u, 6.5f * u, 3f * u)
                    cubicTo(9f * u, 3f * u, 11.3f * u, 4.5f * u, 12f * u, 6f * u)
                    cubicTo(12.7f * u, 4.5f * u, 15f * u, 3f * u, 17.5f * u, 3f * u)
                    cubicTo(23f * u, 3f * u, 26f * u, 12f * u, 12f * u, 21f * u)
                    close()
                }
                if (kind == "heartFilled") drawPath(heart, color)
                else drawPath(heart, color, style = Stroke(1.8f * u))
            }
        }
    }
}
