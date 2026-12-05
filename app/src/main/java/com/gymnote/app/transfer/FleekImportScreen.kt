package com.gymnote.app.transfer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.gymnote.app.training.CatalogSearchField
import com.gymnote.app.training.GymHomeActionCorner
import com.gymnote.app.training.GymHomeActionHeight
import com.gymnote.app.training.EntryMark
import com.gymnote.app.ui.GymHomeAccent
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.training.ExercisePicker
import com.gymnote.app.training.ExerciseVisualPreview
import com.gymnote.app.training.WorkoutDesign
import com.gymnote.app.training.rememberExerciseVisuals
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.training.TitleBar
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import java.util.Locale

@Composable
internal fun FleekImportScreen(
    db: GymDatabase, file: FleekCsvFile, exercises: List<Exercise>, settings: Map<String, String>, busy: Boolean,
    close: () -> Unit, confirm: (Map<String, String>, List<Exercise>) -> Unit,
) {
    val manual = remember(file) { mutableStateMapOf<String, String>() }
    val staged = remember(file) { mutableStateListOf<Exercise>() }
    val catalog = remember(exercises) { exercises.filter { it.deletedAt == null } }
    val known = (catalog + staged).associateBy { it.id }
    val names = remember(catalog) {
        catalog.flatMap { exercise ->
            listOf(exercise.nameKo, exercise.nameEn).filter(String::isNotBlank)
                .map { it.trim().lowercase(Locale.ROOT) to exercise.id }
        }.groupBy({ it.first }, { it.second })
    }
    val keys = remember(file) { file.counts.keys.associateWith(::fleekMappingKey) }
    val automatic = remember(keys, names, settings, catalog) {
        val activeIds = catalog.map { it.id }.toSet()
        keys.mapNotNull { (name, key) ->
            val saved = settings[key]?.takeIf { it in activeIds }
            val exact = names[name.lowercase(Locale.ROOT)]?.distinct()?.singleOrNull()
            (saved ?: exact)?.let { name to it }
        }.toMap()
    }
    val mapping = (automatic + manual).filterValues { it in known }
    val duplicate = file.importKey in settings
    var query by remember(file) { mutableStateOf("") }
    var filter by remember(file) { mutableIntStateOf(0) }
    var choosing by remember(file) { mutableStateOf<String?>(null) }
    var preview by remember(file) { mutableStateOf(false) }
    var recommendation by remember(file) { mutableStateOf<Pair<String, String>?>(null) }
    val filtered = file.counts.keys.filter { name ->
        name.contains(query.trim(), ignoreCase = true) &&
            (filter == 0 || (name in mapping) == (filter == 1))
    }
    val selected = choosing
    fun back() {
        if (!busy) {
            when {
                recommendation != null -> recommendation = null
                choosing != null -> choosing = null
                preview -> preview = false
                else -> close()
            }
        }
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            val safeInsets = WindowInsets.safeDrawing.union(WindowInsets.safeGestures.only(WindowInsetsSides.Bottom))
            Column(Modifier.fillMaxSize().windowInsetsPadding(safeInsets).imePadding()) {
                when {
                    selected != null -> key(selected) {
                        ExercisePicker(db, onBack = { choosing = null }, single = true, allowCardioSelection = true,
                            stagedExercises = staged.toList(),
                            stageCustomExercise = { exercise ->
                                staged.add(exercise)
                                manual[selected] = exercise.id
                                choosing = null
                            },
                            onAdd = { ids -> manual[selected] = ids.single(); choosing = null })
                    }
                    preview -> {
                        TitleBar(gymString(R.string.csv_import_preview), ::back)
                        val existing = file.counts.keys.count { name ->
                            val id = mapping[name]
                            if (id != null) staged.none { it.id == id }
                            else catalog.any { it.custom && it.nameKo == name }
                        }
                        FleekPreviewCards(file, existing, duplicate, Modifier.weight(1f))
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Button(onClick = { confirm(mapping, staged.toList()) }, enabled = !busy && !duplicate,
                            shape = RoundedCornerShape(WorkoutDesign.buttonCorner),
                            colors = ButtonDefaults.buttonColors(containerColor = GymHomeAccent, contentColor = Color.Black),
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 26.dp)
                                .heightIn(min = WorkoutDesign.buttonHeight)) {
                            MenuIcon("download", Color.Black, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(gymString(R.string.confirm_import), textAlign = TextAlign.Center)
                        }
                    }
                    else -> {
                        TitleBar("CSV 운동 종목 매칭", ::back)
                        val colors = MaterialTheme.colorScheme
                        CatalogSearchField(query, { query = it }, "CSV 종목명 검색",
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("전체", "매칭 완료", "미매칭").forEachIndexed { index, label ->
                                FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = colors.surfaceContainer, labelColor = colors.onSurfaceVariant,
                                        selectedContainerColor = GymHomeAccent, selectedLabelColor = Color.Black))
                            }
                        }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filtered, key = { it }) { name ->
                                val match = known[mapping[name]]
                                val suggestions = remember(name, catalog, match) {
                                    if (match != null) emptyList() else suggestedExercises(name, catalog)
                                }
                                ExerciseMatchCard(name, file.counts.getValue(name), match, suggestions,
                                    change = { choosing = name }, choose = { recommendation = name to it.id })
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, top = 12.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f).padding(start = 22.dp), contentAlignment = Alignment.CenterStart) {
                                Text(if (duplicate) "이미 가져온 파일" else "매칭 ${mapping.size} / ${file.counts.size}",
                                    fontSize = LocalTextStyle.current.fontSize * 1.15f)
                            }
                            Button(onClick = { preview = true },
                                modifier = Modifier.fillMaxWidth(.45f).heightIn(min = GymHomeActionHeight),
                                shape = RoundedCornerShape(GymHomeActionCorner),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                                Text(gymString(R.string.csv_import_preview), textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
    recommendation?.let { (name, id) ->
        val exercise = known[id]
        if (exercise != null) CsvRecommendationPreview(
            exercise = exercise,
            sourceName = name,
            close = { recommendation = null },
            more = { recommendation = null; choosing = name },
            match = { manual[name] = id; recommendation = null },
        )
    }
}

@Composable
private fun FleekPreviewCards(file: FleekCsvFile, existing: Int, duplicate: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val lime = colors.primary
    val yellow = Color(0xFFF4CD45)
    val newCount = file.counts.size - existing
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MenuCard("운동 기록 요약") {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${file.firstDate} ~ ${file.lastDate}", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("운동 기록" to file.workoutCount, "종목" to file.counts.size, "세트" to file.rows.size)
                            .forEach { (label, value) ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(value.toString(), color = lime, style = MaterialTheme.typography.titleLarge)
                                    Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                    }
                }
            }
        }
        item {
            MenuCard("종목 등록 정보") {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewDetail("기존 운동 연결", "${existing}개", lime)
                    PreviewDetail("신규 커스텀 운동", "${newCount}개", yellow)
                    LinearProgressIndicator(progress = { existing.toFloat() / file.counts.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(), color = lime, trackColor = yellow)
                    Text("미매칭 종목은 원본 이름으로 자동 등록됩니다.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            MenuCard("데이터 처리 안내") {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PreviewDetail("중복 가져오기", if (duplicate) "이미 가져온 파일" else "이력 없음")
                    PreviewDetail("저장하지 않는 필드", "운동 시간 ${file.durationCount}행 · 거리 ${file.distanceCount}행")
                    PreviewDetail("횟수가 없거나 0인 세트", "${file.setsWithoutReps}행 · 미완료로 보존")
                    if (file.unsupportedRpeCount > 0) {
                        PreviewDetail("지원 범위 밖의 RPE", "${file.unsupportedRpeCount}행 · 미입력")
                    }
                    PreviewDetail("원본 이름 보존", "알 수 없는 세트 유형 ${file.unknownTypeCount}행 · 그립 ${file.unknownGripCount}행")
                    HorizontalDivider(color = colors.outlineVariant)
                    Text("날짜와 시간은 한국 시간으로 표시합니다. 동일한 Date의 세트는 한 운동 기록으로 묶습니다.",
                        style = MaterialTheme.typography.bodySmall)
                    Text("개별 운동 시간·거리 및 전체 소요 시간은 환산하지 않습니다. RPE -1은 실제 RPE로 계산하지 않습니다.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun PreviewDetail(label: String, value: String, ink: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1.25f), color = ink, textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CsvRecommendationPreview(
    exercise: Exercise, sourceName: String, close: () -> Unit, more: () -> Unit, match: () -> Unit,
) {
    val visuals = rememberExerciseVisuals()
    val title = exercise.displayName()
    val header = Color(0xFF242424)
    val muted = Color(0xFFADADAD)
    val divider = Color(0xFF393939)
    val shape = RoundedCornerShape(WorkoutDesign.buttonCorner)
    val darkButton = ButtonDefaults.buttonColors(containerColor = Color(0xFF303030), contentColor = Color.White)
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF181818), contentColor = Color.White,
        dragHandle = { Box(Modifier.fillMaxWidth().background(header), contentAlignment = Alignment.Center) {
            BottomSheetDefaults.DragHandle(color = muted)
        } }) {
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().background(header).padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
                Text(gymString(R.string.csv_source_exercise, sourceName), color = muted,
                    style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            HorizontalDivider(color = divider)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExerciseVisualPreview(visuals[exercise.id], exercise.id, title) { playing, toggle ->
                    Button(onClick = toggle, shape = shape, colors = darkButton) {
                        EntryMark(if (playing) "stop" else "play", Color.White, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(gymString(if (playing) R.string.exercise_stop_animation else R.string.exercise_play_animation),
                            textAlign = TextAlign.Center)
                    }
                }
                val details = listOfNotNull(
                    Triple(R.string.csv_primary_muscle, displayMuscles(exercise.primaryMuscle).ifBlank { "—" }, GymHomeAccent),
                    Triple(R.string.csv_secondary_muscle, displayMuscles(exercise.secondaryMuscle).ifBlank { "—" }, Color.White),
                    exercise.equipment.takeIf(String::isNotBlank)?.let {
                        Triple(R.string.csv_exercise_equipment, optionLabel(it), Color.White)
                    },
                )
                Surface(Modifier.fillMaxWidth(), shape = shape, color = header) {
                    Column {
                        details.forEachIndexed { index, (label, value, ink) ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = divider)
                            Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(gymString(label), Modifier.weight(1f), color = muted, style = MaterialTheme.typography.bodyMedium)
                                Text(value, Modifier.weight(2f), color = ink, textAlign = TextAlign.End,
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        val padding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .heightIn(min = WorkoutDesign.buttonHeight).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = close, modifier = Modifier.weight(1f).fillMaxHeight(), shape = shape,
                contentPadding = padding, colors = ButtonDefaults.textButtonColors(contentColor = muted)) {
                Text(gymString(R.string.cancel), textAlign = TextAlign.Center)
            }
            Button(onClick = more, modifier = Modifier.weight(1f).fillMaxHeight(), shape = shape,
                contentPadding = padding, colors = darkButton) {
                Text(gymString(R.string.more), textAlign = TextAlign.Center)
            }
            Button(onClick = match, modifier = Modifier.weight(2.1f).fillMaxHeight(), shape = shape, contentPadding = padding,
                colors = ButtonDefaults.buttonColors(containerColor = GymHomeAccent, contentColor = Color.Black)) {
                EntryMark("check", Color.Black, Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text(gymString(R.string.csv_match_this_exercise), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ExerciseMatchCard(
    name: String, count: Int, match: Exercise?, suggestions: List<Exercise>,
    change: () -> Unit, choose: (Exercise) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val statusColor by animateColorAsState(
        if (match == null) Color(0xFFF4CD45) else GymHomeAccent,
        tween(GymMotion.tab), label = "CSV match status",
    )
    val shape = RoundedCornerShape(10.dp)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().animateContentSize(tween(GymMotion.expand)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${count}세트", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Text(if (match != null) "매칭 완료" else "미매칭",
                            color = statusColor, style = MaterialTheme.typography.labelMedium)
                    }
                }
                TextButton(onClick = change) { Text("종목 변경") }
            }
            if (match != null) {
                Row(Modifier.padding(top = 3.dp, bottom = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    EntryMark("check", statusColor, Modifier.size(15.dp))
                    Text(match.displayName(), style = MaterialTheme.typography.bodyMedium)
                }
            } else if (suggestions.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(top = 4.dp, bottom = 6.dp), color = colors.outlineVariant)
                Text("추천 종목", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    suggestions.forEach { candidate ->
                        Surface(onClick = { choose(candidate) }, shape = shape,
                            color = colors.surfaceContainerHighest, contentColor = colors.onSurface) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(candidate.displayName(), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                EntryMark("next", colors.onSurfaceVariant, Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun suggestedExercises(name: String, catalog: List<Exercise>): List<Exercise> {
    fun tokens(value: String) = value.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length > 1 }.toSet()
    val source = tokens(name)
    if (source.isEmpty()) return emptyList()
    val joined = source.joinToString("")
    return catalog.mapNotNull { exercise ->
        val score = listOf(exercise.nameKo, exercise.nameEn, exercise.aliases).maxOf { value ->
            val target = tokens(value)
            val compact = target.joinToString("")
            val overlaps = source.intersect(target).size
            if (compact.length >= 3 && joined.length >= 3 && (joined.contains(compact) || compact.contains(joined)))
                10 + overlaps else overlaps
        }
        if (score == 0) null else exercise to score
    }.sortedByDescending { it.second }.take(3).map { it.first }
}
