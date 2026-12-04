package com.gymnote.app.history

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter

internal fun Exception.userMessage(): String {
    if (this is CancellationException) throw this
    return if (this is IllegalArgumentException || this is IllegalStateException)
        localizedMessage ?: "작업을 완료할 수 없습니다."
    else "기록을 읽거나 저장할 수 없습니다. 다시 시도하세요."
}

@Composable
internal fun HistoryAction(label: String, click: () -> Unit) {
    TextButton(onClick = click, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(label, fontSize = 13.sp) }
}

@Composable
internal fun HistoryHeader(title: String, back: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        back?.let { HistoryAction("뒤로", it) }
        Text(title, Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
internal fun HistoryConfirm(title: String, body: String, confirm: String,
    onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = { Text(body) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(gymString(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } })
}

@Composable
internal fun HistoryError(message: String?, dismiss: () -> Unit) {
    if (message != null) AlertDialog(onDismissRequest = dismiss, title = { Text(gymString(R.string.check_history)) },
        text = { Text(message) }, confirmButton = { TextButton(onClick = dismiss) { Text(gymString(R.string.confirm)) } })
}

internal fun clockLabel(row: Workout, options: HistoryOptions): String {
    val time = row.startedAt ?: return "시간 미입력"
    val format = if (options.clock24) timeDisplay else DateTimeFormatter.ofPattern("a h:mm", java.util.Locale.KOREAN)
    return Instant.ofEpochMilli(time).atZone(ZoneId.of(row.zoneId)).format(format)
}

@Composable
fun HistoryScreen(db: GymDatabase, onResumeWorkout: () -> Unit = {}, onFocusChange: (Boolean) -> Unit = {}) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsState(emptyList())
    val instances by remember(db) { dao.instances() }.collectAsState(emptyList())
    val settings by remember(db) { dao.settings() }.collectAsState(emptyList())
    val options = remember(settings) { settings.historyOptions() }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var muscles by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var action by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusCallback by rememberUpdatedState(onFocusChange)
    val focused = editor != null || details != null
    LaunchedEffect(focused) { focusCallback(focused) }
    DisposableEffect(Unit) { onDispose { focusCallback(false) } }
    val shown = remember(workouts, instances, day, month, query) {
        visibleHistory(workouts, instances, month, day, query)
    }
    val doRestart: (String) -> Unit = { id ->
        action = null
        scope.launch {
            try {
                val existing = dao.active()
                if (existing != null) blocked = true else {
                    val original = requireNotNull(dao.workout(id))
                    GymRepository(db).createDraft(original.title, id, original.gymId)
                    details = null
                    onResumeWorkout()
                }
            } catch (e: Exception) { problem = e.userMessage() }
        }
    }
    val selectedForEdit = editor
    val selectedDetail = details
    when {
        selectedForEdit != null -> key(selectedForEdit) {
            HistoryEditor(db, selectedForEdit.takeUnless { it == "new" },
                day ?: LocalDate.now().toString(), options.unit,
                onBack = { editor = null },
                onSaved = { id -> editor = null; details = id })
        }
        selectedDetail != null -> {
            BackHandler { details = null }
            HistoryDetail(db, selectedDetail, options, { details = null }, { action = selectedDetail })
        }
        else -> {
            BackHandler(enabled = query != null) { query = null }
            Column(Modifier.fillMaxSize()) {
                HistoryHeader(gymString(R.string.history)) {
                    HistoryAction(gymString(if (query == null) R.string.search else R.string.close_search)) { query = if (query == null) "" else null }
                    HistoryAction(gymString(R.string.add)) { editor = "new" }
                }
                if (query != null) OutlinedTextField(query.orEmpty(), { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    label = { Text(gymString(R.string.search_history)) }, singleLine = true)
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (query == null) item {
                        val ym = YearMonth.parse(month)
                        val monthWorkouts = remember(workouts, month) {
                            workouts.filter { it.status == "FINISHED" && it.deletedAt == null && it.date.startsWith(month) }
                        }
                        val namesByDay = remember(monthWorkouts, instances) {
                            val byId = monthWorkouts.associate { it.id to it.date }
                            instances.filter { it.workoutId in byId }
                                .groupBy { byId.getValue(it.workoutId) }
                                .mapValues { (_, rows) -> rows.map { it.primaryMuscle }.filter { it.isNotBlank() }.distinct() }
                        }
                        HistoryCalendar(ym, monthWorkouts.groupingBy { it.date }.eachCount(), namesByDay, day, muscles,
                            options.sundayFirst, { month = it.toString(); day = null }, { day = if (day == it) null else it },
                            { muscles = !muscles })
                    }
                    if (shown.isEmpty()) item {
                        Text(gymString(if (query != null) R.string.no_search_results else R.string.history_empty),
                            Modifier.fillMaxWidth().padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(shown, key = { it.id }) { w ->
                        Row(Modifier.fillMaxWidth().clickable { details = w.id }.padding(start = 16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                Text(w.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Text("${w.date}  ${clockLabel(w, options)} · ${w.elapsedMs / 60_000}분", fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HistoryAction(gymString(R.string.more)) { action = w.id }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    val selected = workouts.find { it.id == action && it.deletedAt == null }
    if (selected != null) AlertDialog(onDismissRequest = { action = null }, title = { Text(selected.title) },
        text = { Column {
            HistoryAction("기록으로 운동 시작") { doRestart(selected.id) }
            HistoryAction("운동기록 수정") { editor = selected.id; action = null }
            HistoryAction("운동기록 삭제") { remove = selected.id; action = null }
        } }, confirmButton = { HistoryAction("닫기") { action = null } })
    remove?.let { id ->
        HistoryConfirm(gymString(R.string.history_delete), gymString(R.string.trash_retention), gymString(R.string.move_to_trash), { remove = null }) {
            remove = null
            scope.launch {
                try {
                    GymRepository(db).setDeleted(id, true)
                    if (details == id) details = null
                } catch (e: Exception) { problem = e.userMessage() }
            }
        }
    }
    if (blocked) HistoryConfirm("진행 중인 운동이 있습니다", "기존 운동으로 돌아가거나 취소할 수 있습니다.", "이어하기",
        { blocked = false }) { blocked = false; details = null; onResumeWorkout() }
    HistoryError(problem) { problem = null }
}

private val musclePalette = listOf(Color(0xFFBA67EC), Color(0xFFEEA654), Color(0xFF22BA9C),
    Color(0xFF709BEC), Color(0xFFE56B87), Color(0xFF82BC58), Color(0xFFD8BA50))
private fun muscleColor(name: String) = musclePalette[Math.floorMod(name.hashCode(), musclePalette.size)]

@Composable
private fun HistoryCalendar(month: YearMonth, counts: Map<String, Int>, namesByDay: Map<String, List<String>>,
    selected: String?, muscles: Boolean, sunday: Boolean, onMonth: (YearMonth) -> Unit, onDay: (String) -> Unit,
    toggle: () -> Unit) {
    val context = LocalContext.current
    val today = LocalDate.now().toString()
    val labels = if (sunday) "일월화수목금토" else "월화수목금토일"
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp).background(MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.shapes.medium).padding(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${month.year}년 ${month.monthValue}월",
                Modifier.weight(1f).clickable {
                    DatePickerDialog(context, { _, y, m, _ -> onMonth(YearMonth.of(y, m + 1)) },
                        month.year, month.monthValue - 1, 1).apply {
                        datePicker.minDate = LocalDate.of(1900, 1, 1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        datePicker.maxDate = LocalDate.of(2100, 12, 31).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }.show()
                }.padding(8.dp), fontWeight = FontWeight.Bold)
            HistoryAction(if (muscles) "사용근육" else "기록개수", toggle)
            TextButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = month > YearMonth.of(1900, 1),
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(38.dp).semantics { contentDescription = "이전 달" }) { Text("‹") }
            TextButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.of(2100, 12),
                contentPadding = PaddingValues(0.dp), modifier = Modifier.width(38.dp).semantics { contentDescription = "다음 달" }) { Text("›") }
        }
        Row { labels.forEach { Box(Modifier.weight(1f).height(24.dp), contentAlignment = Alignment.Center) {
            Text(it.toString(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } } }
        monthGrid(month, sunday).chunked(7).forEach { week -> Row {
            week.forEach { date ->
                if (date == null) Spacer(Modifier.weight(1f)) else {
                    val iso = date.toString()
                    val count = counts[iso] ?: 0
                    val active = iso == selected
                    Column(Modifier.weight(1f).heightIn(min = 42.dp).clickable { onDay(iso) }
                        .semantics(mergeDescendants = true) { contentDescription = "$iso · 운동 ${count}회"; this.selected = active },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(24.dp).background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                            CircleShape), contentAlignment = Alignment.Center) {
                            Text(date.dayOfMonth.toString(), fontSize = 12.sp,
                                color = when { active -> MaterialTheme.colorScheme.onPrimary; today == iso -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurface })
                        }
                        Row(Modifier.height(12.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (muscles) namesByDay[iso].orEmpty().take(5).forEach { m ->
                                Spacer(Modifier.size(5.dp).background(muscleColor(m), CircleShape))
                            } else if (count > 0) Text(count.toString(), fontSize = 10.sp, lineHeight = 11.sp,
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        } }
        if (muscles && namesByDay.isNotEmpty()) {
            val names = namesByDay.values.flatten().distinct().sorted()
            names.chunked(5).forEach { chunk ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.Center) {
                    chunk.forEach { m ->
                        Text("●", fontSize = 10.sp, color = muscleColor(m))
                        Text(" $m  ", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
