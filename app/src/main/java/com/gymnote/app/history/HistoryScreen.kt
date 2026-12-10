package com.gymnote.app.history

import androidx.activity.compose.BackHandler
import com.gymnote.app.ui.ScreenMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.metrics.BodyComparisonPage
import com.gymnote.app.metrics.BodyEditor
import com.gymnote.app.metrics.BodyRecords
import com.gymnote.app.training.EntryOptionRow
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.training.WorkoutDesign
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
fun HistoryScreen(
    db: GymDatabase, onResumeWorkout: () -> Unit = {}, onEnterWeight: (String) -> Unit = {},
    newBodyDate: String? = null, onBodyDateHandled: () -> Unit = {}, onFocusChange: (Boolean) -> Unit = {},
) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsState(emptyList())
    val instances by remember(db) { dao.instances() }.collectAsState(emptyList())
    val settings by remember(db) { dao.settings() }.collectAsState(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsState(emptyList())
    val bodies by remember(db) { dao.bodies() }.collectAsState(emptyList())
    val options = remember(settings) { settings.historyOptions() }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var day by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var bodyTab by rememberSaveable { mutableStateOf(false) }
    var bodyEditor by rememberSaveable { mutableStateOf<String?>(null) }
    var bodyCompare by rememberSaveable { mutableStateOf(false) }
    var bodyDraftDate by rememberSaveable { mutableStateOf<String?>(null) }

    var muscles by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var workoutDraftDate by rememberSaveable { mutableStateOf<String?>(null) }
    var action by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusCallback by rememberUpdatedState(onFocusChange)
    val focused = workoutDraftDate != null || editor != null || details != null || bodyEditor != null || bodyCompare
    val dayMarks = remember(workouts, instances, sets, bodies, muscles) {
        historyDayMarks(workouts, instances, sets, bodies, muscles)
    }
    LaunchedEffect(newBodyDate) {
        if (newBodyDate != null) {
            bodyTab = true
            bodyCompare = false
            details = null
            editor = null
            workoutDraftDate = null
            action = null
            bodyDraftDate = newBodyDate
            bodyEditor = "new"
            onBodyDateHandled()
        }
    }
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
    ScreenMotion(Triple(details, bodyEditor, bodyCompare), Modifier.fillMaxSize(), direction = { _, new ->
        if (new.first == null && new.second == null && !new.third) -1 else 1
    }) { (selectedDetail, selectedBody, compare) ->
    when {
        compare -> BodyComparisonPage(bodies, options.unit) { bodyCompare = false }
        selectedBody != null -> key(selectedBody) {
            val record = bodies.find { it.id == selectedBody && it.deletedAt == null }
            if (selectedBody == "new" || record != null) {
                BodyEditor(db, record, options.unit, initialDay = bodyDraftDate ?: LocalDate.now().toString()) {
                    bodyEditor = null
                    bodyDraftDate = null
                }
            } else {
                BackHandler { bodyEditor = null }
            }
        }
        selectedDetail != null -> {
            BackHandler { details = null }
            HistoryDetail(db, selectedDetail, options, { details = null }, { action = selectedDetail }, onEnterWeight)
        }
        else -> {
            BackHandler(enabled = !bodyTab && query != null) { query = null }
            Column(Modifier.fillMaxSize().background(WorkoutDesign.background)) {
                HistoryMainHeader(if (bodyTab) 1 else 0, { bodyTab = it == 1; query = null }, { bodyCompare = true }) {
                    if (!bodyTab) workoutDraftDate = day ?: LocalDate.now().toString() else {
                        bodyDraftDate = null
                        bodyEditor = "new"
                    }
                }
                if (bodyTab) {
                    BodyRecords(db, bodies, options.unit) { bodyEditor = it }
                } else {
                    if (query != null) OutlinedTextField(query.orEmpty(), { query = it },
                        Modifier.fillMaxWidth().padding(horizontal = WorkoutDesign.historyInset),
                        label = { Text(gymString(R.string.search_history)) }, singleLine = true)
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = WorkoutDesign.historyInset)) {
                        if (query == null) item {
                            HistoryCalendar(YearMonth.parse(month), dayMarks, day, muscles,
                                { month = it.toString(); day = null }, { date ->
                                    month = YearMonth.from(LocalDate.parse(date)).toString()
                                    day = if (day == date) null else date
                                }, { muscles = !muscles })
                        }
                        if (shown.isEmpty()) item {
                            HistoryEmpty(gymString(if (query != null) R.string.no_search_results else R.string.history_empty))
                        }
                        items(shown, key = { it.id }) { workout ->
                            HistoryWorkoutRow(workout, options, { details = workout.id }, { action = workout.id })
                        }
                        item {
                            HistoryAction(gymString(if (query == null) R.string.search else R.string.close_search)) {
                                query = if (query == null) "" else null
                            }
                        }
                    }
                }
            }
        }
    }
    }
    workoutDraftDate?.let { date ->
        key(date) {
            HistoryEditor(db, null, date, options.unit,
                onBack = { workoutDraftDate = null },
                onSaved = { _, savedDate ->
                    workoutDraftDate = null
                    query = null
                    day = savedDate
                    month = YearMonth.from(LocalDate.parse(savedDate)).toString()
                })
        }
    }
    editor?.let { id ->
        key(id) {
            HistoryEditor(db, id, day ?: LocalDate.now().toString(), options.unit,
                onBack = { editor = null }, onSaved = { saved, _ -> editor = null; details = saved })
        }
    }
    val selected = workouts.find { it.id == action && it.deletedAt == null }
    if (selected != null) EntryOptionSheet(selected.title, { action = null }) {
        EntryOptionRow("play", gymString(R.string.history_start_from_record)) { doRestart(selected.id) }
        EntryOptionRow("pencil", gymString(R.string.history_edit_workout)) { editor = selected.id; action = null }
        EntryOptionRow("trash", gymString(R.string.history_delete_workout)) { remove = selected.id; action = null }
    }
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
