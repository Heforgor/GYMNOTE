package com.gymnote.app.training

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.history.WorkoutResultScreen
import com.gymnote.app.preferences.homeOrder
import com.gymnote.app.preferences.homeVisible
import com.gymnote.app.metrics.GoalSummary
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@Composable
fun TrainingScreen(db: GymDatabase, resumeSignal: Int = 0, onFocusChange: (Boolean) -> Unit) {
    val context = LocalContext.current.applicationContext
    val repo = remember(db, context) { GymRepository(db, boot = { deviceBootCount(context) }) }
    val edits = remember(db) { TrainingEdits(db) }
    val workouts by remember(db) { repo.dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val items by remember(db) { repo.dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val rows by remember(db) { repo.dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val gyms by remember(db) { repo.dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    val options = LocalOptions.current
    val write = rememberWrite()
    val active = workouts.firstOrNull { it.activeSlot == 1 }
    val history = workouts.filter { it.status == "FINISHED" && it.deletedAt == null }
    val routines = workouts.filter { it.status == "ROUTINE" && it.deletedAt == null }
    var page by rememberSaveable { mutableStateOf("home") }
    var workoutId by rememberSaveable { mutableStateOf<String?>(null) }
    var itemId by rememberSaveable { mutableStateOf<String?>(null) }
    var returnPage by rememberSaveable { mutableStateOf("overview") }
    var confirm by remember { mutableStateOf("") }
    var makeRoutine by rememberSaveable { mutableStateOf(false) }
    var homeMenu by remember { mutableStateOf(false) }
    var routineMenuId by rememberSaveable { mutableStateOf<String?>(null) }
    var editRoutine by rememberSaveable { mutableStateOf("") }
    var selectedSource by rememberSaveable { mutableStateOf<String?>(null) }
    var replacingId by rememberSaveable { mutableStateOf<String?>(null) }
    var changes by remember { mutableStateOf(emptyList<String>()) }
    var prBanner by remember { mutableStateOf<String?>(null) }
    val deletedExerciseNotice = remember { SnackbarHostState() }
    var choosePlace by remember { mutableStateOf(false) }
    var handledSignal by rememberSaveable { mutableIntStateOf(0) }
    val selected = workouts.find { it.id == workoutId }
    val routine = routines.find { it.id == routineMenuId }
    val sessionItems = remember(items, workoutId) { items.filter { it.workoutId == workoutId } }
    val sessionSets = remember(sessionItems, rows) {
        val ids = sessionItems.map { it.id }.toSet()
        rows.filter { it.instanceId in ids }
    }
    val item = sessionItems.find { it.id == itemId }

    LaunchedEffect(page) { onFocusChange(page != "home") }
    fun back() {
        page = when (page) {
            "sets" -> "overview"
            "pick-overview" -> returnPage
            "replace-exercise" -> returnPage
            else -> "home"
        }
    }
    BackHandler(page != "home", onBack = ::back)
    fun openWorkout(row: Workout) {
        workoutId = row.id
        itemId = row.activeInstanceId
        page = "overview"
    }
    LaunchedEffect(resumeSignal, active?.id) {
        if (resumeSignal > handledSignal && active != null) {
            handledSignal = resumeSignal
            openWorkout(active)
        }
    }
    fun create(source: Workout?) {
        if (active != null) {
            selectedSource = source?.id
            confirm = "replace-session"
        } else {
            write {
                workoutId = repo.createDraft(source?.title ?: defaultTitle(), source?.id)
                itemId = null
                page = "overview"
            }
        }
    }
    fun selectItem(row: WorkoutExercise) {
        itemId = row.id
        page = "sets"
        write { edits.changeWorkout(row.workoutId) { it.copy(activeInstanceId = row.id) } }
    }
    LaunchedEffect(prBanner) {
        if (prBanner != null) {
            delay(3500)
            prBanner = null
        }
    }
    Column(Modifier.fillMaxSize()) {
        prBanner?.let {
            Text(it, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primaryContainer).padding(9.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.weight(1f)) {
            when (page) {
                "home" -> HomeScreen(db,
                    routines.sortedByDescending { routineRow -> history.firstOrNull { it.routineId == routineRow.id }?.createdAt ?: routineRow.createdAt },
                    history, items, rows, active, ::openWorkout, ::create, { homeMenu = true }, { routineMenuId = it.id }
                )
                "pick-routine" -> ExercisePicker(db, ::back, onAdd = { ids ->
                    write {
                        workoutId = repo.createRoutine(defaultTitle(), ids)
                        page = "overview"
                    }
                })
                "pick-overview" -> ExercisePicker(db, ::back, onAdd = { ids ->
                    workoutId?.let { id -> write { repo.addExercises(id, ids); page = returnPage } }
                })
                "replace-exercise" -> ExercisePicker(db, ::back, single = true, onAdd = { ids ->
                    sessionItems.find { it.id == replacingId }?.let { item ->
                        write {
                            edits.replace(item, ids.single())
                            page = returnPage
                        }
                    }
                })
                "from-history" -> Column(Modifier.fillMaxSize()) {
                    TitleBar("기록에서 불러오기", ::back)
                    LazyColumn {
                        if (history.isEmpty()) item { Text("완료한 운동이 없습니다", Modifier.padding(16.dp)) }
                        items(history, key = { it.id }) { row ->
                            PickLine(row.title, {
                                write {
                                    workoutId = repo.copyRoutine(row.id, row.title)
                                    page = "overview"
                                }
                            }, row.date)
                        }
                    }
                }
                "overview" -> selected?.let { row ->
                    val isRoutine = row.status == "ROUTINE"
                    OverviewScreen(row, sessionItems, sessionSets, ::back, ::selectItem,
                        add = { returnPage = page; page = "pick-overview" },
                        primary = {
                            when (row.status) {
                                "ROUTINE" -> create(row)
                                "DRAFT" -> confirm = "start"
                                else -> { makeRoutine = false; confirm = "finish" }
                            }
                        },
                        stop = { confirm = "discard" },
                        rename = { title -> write { edits.changeWorkout(row.id) { it.copy(title = title) } } },
                        routine = isRoutine,
                        place = gyms.find { it.id == row.gymId }?.name ?: "장소 미지정",
                        choosePlace = { choosePlace = true }.takeIf { row.status == "DRAFT" && gyms.isNotEmpty() },
                        move = { exercise, offset -> write { edits.move(exercise, offset) } },
                        link = { exercise -> write { edits.link(exercise) } },
                        remove = { exercise -> write {
                            val deleted = edits.remove(exercise)
                            if (deleted != null) {
                                val undo = withTimeoutOrNull(8_000) {
                                    deletedExerciseNotice.showSnackbar("운동을 제거했습니다.", "실행 취소",
                                        duration = SnackbarDuration.Indefinite)
                                }
                                if (undo == SnackbarResult.ActionPerformed) edits.restoreExercise(deleted)
                            }
                        } },
                        replace = { exercise ->
                            replacingId = exercise.id
                            returnPage = "overview"
                            page = "replace-exercise"
                        },
                        pause = { write { if (row.status == "PAUSED") repo.resume(row.id) else repo.pause(row.id) } })
                }
                "sets" -> if (selected != null && item != null) {
                    val current = item
                    WorkoutEntry(
                        selected, current, sessionItems, sessionSets, repo, edits, ::back,
                        advance = { row ->
                            val index = sessionItems.indexOfFirst { it.id == current.id }
                            val next = sessionItems.drop(index + 1).firstOrNull { !row || rows.any { set ->
                                set.instanceId == it.id && !set.done
                            } }
                            if (next == null) page = "overview" else selectItem(next)
                        },
                        previous = {
                            sessionItems.getOrNull(sessionItems.indexOfFirst { it.id == current.id } - 1)?.let(::selectItem)
                        },
                        selectItem = { id -> sessionItems.find { it.id == id }?.let(::selectItem) },
                        notifyPr = { prBanner = it },
                        add = { returnPage = "sets"; page = "pick-overview" }
                    )
                }
                "result" -> workoutId?.let { WorkoutResultScreen(db, it, ::back) }
            }
        }
        SnackbarHost(deletedExerciseNotice)
    }

    if (homeMenu) Options("루틴 추가", { homeMenu = false }) {
        PickLine("나만의 루틴 추가", { homeMenu = false; page = "pick-routine" })
        PickLine("기록에서 불러오기", { homeMenu = false; page = "from-history" })
    }
    if (routine != null && editRoutine.isBlank()) Options(routine.title, { routineMenuId = null }) {
        PickLine("이름 수정", { editRoutine = "name" })
        PickLine("루틴 메모", { editRoutine = "memo" })
        PickLine("복제", {
            write { repo.copyRoutine(routine.id, "${routine.title} 복사"); routineMenuId = null }
        })
        PickLine("삭제", { editRoutine = "delete" })
    }
    if (routine != null) when (editRoutine) {
        "name", "memo" -> {
            val isMemo = editRoutine == "memo"
            EditText(if (isMemo) "루틴 메모" else "이름 수정",
                if (isMemo) routine.memo else routine.title, { editRoutine = "" }, allowBlank = isMemo) { value ->
                write {
                    edits.changeWorkout(routine.id) { if (isMemo) it.copy(memo = value) else it.copy(title = value) }
                    editRoutine = ""
                    routineMenuId = null
                }
            }
        }
        "delete" -> Confirm("루틴 삭제", "휴지통으로 이동합니다. 과거 운동 기록은 보존됩니다.", { editRoutine = "" }, {
            write { repo.setDeleted(routine.id, true); editRoutine = ""; routineMenuId = null }
        }, "삭제")
    }
    when (confirm) {
        "start" -> Confirm("운동 시작", "운동을 시작하시겠습니까?", { confirm = "" }, {
            val id = workoutId
            if (id != null) write {
                repo.start(id)
                confirm = ""
                repo.dao.items(id).firstOrNull()?.let(::selectItem)
            }
        }, "시작")
        "discard" -> Confirm("운동 중단", "운동을 중단하면 현재 기록이 저장되지 않습니다.", { confirm = "" }, {
            workoutId?.let { id -> write { repo.discard(id); confirm = ""; page = "home" } }
        }, "중단")
        "replace-session" -> AlertDialog(
            onDismissRequest = { confirm = "" }, title = { Text("진행 중인 운동") },
            text = { Text("${active?.title.orEmpty()}을 이어서 할 수 있습니다. 새로 시작하면 현재 운동을 중단합니다.") },
            confirmButton = { TextButton(onClick = {
                confirm = ""
                active?.let(::openWorkout)
            }) { Text("이어하기") } },
            dismissButton = { TextButton(onClick = { confirm = "replace-confirm" }) { Text("중단 후 새 운동") } }
        )
        "replace-confirm" -> Confirm("운동 중단", "현재 운동을 중단하고 새 운동을 준비하시겠습니까?", { confirm = "" }, {
            write {
                active?.let { repo.discard(it.id) }
                val source = workouts.find { it.id == selectedSource }
                workoutId = repo.createDraft(source?.title ?: defaultTitle(), source?.id)
                confirm = ""
                page = "overview"
            }
        }, "새 운동")
        "finish" -> selected?.let { row ->
            val count = sessionSets.count { it.done }
            AlertDialog(onDismissRequest = { confirm = "" }, title = { Text("운동 완료") }, text = {
                Column {
                    Text(if (count == 0) "완료한 세트가 없습니다. 이 운동을 저장하시겠습니까?"
                        else "${count}개 완료 세트를 포함해 운동을 저장하시겠습니까?")
                    if (row.routineId == null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(makeRoutine, { makeRoutine = it })
                        Text("루틴 만들기")
                    }
                }
            }, confirmButton = { TextButton(onClick = { write {
                val differences = if (row.routineId != null && options["confirmRoutineUpdate"] != "false")
                    repo.routineChanges(row.id) else emptyList()
                val saved = repo.finish(row.id)
                confirm = ""
                page = "result"
                if (saved && makeRoutine) repo.copyRoutine(row.id, row.title)
                if (saved) changes = differences
            } }) { Text("저장") } }, dismissButton = { TextButton(onClick = { confirm = "" }) { Text("취소") } })
        }
    }
    if (choosePlace) Options("운동 장소", { choosePlace = false }) {
        (listOf(null to "장소 미지정") + gyms.map { it.id to it.name }).forEach { (id, name) ->
            PickLine(name, {
                workoutId?.let { workout -> write {
                    edits.changeWorkout(workout) { it.copy(gymId = id) }
                    choosePlace = false
                } }
            })
        }
    }
    if (changes.isNotEmpty() && selected != null) Options("루틴 변경 확인", { changes = emptyList() }) {
        changes.forEach { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) }
        Text("완료 세트의 실제 값과 미완료 세트에 입력된 계획값이 루틴에 저장됩니다.",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        PickLine("기존 루틴 업데이트", { write { repo.updateRoutineFromWorkout(selected.id); changes = emptyList() } })
        PickLine("새 루틴으로 저장", { write { repo.copyRoutine(selected.id, selected.title); changes = emptyList() } })
        PickLine("그대로 유지", { changes = emptyList() })
    }
}

@Composable
internal fun SessionMiniBar(db: GymDatabase, active: Workout, open: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val repo = remember(db, context) { GymRepository(db, boot = { deviceBootCount(context) }) }
    val write = rememberWrite()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var stop by remember { mutableStateOf(false) }
    val state = active.status
    LaunchedEffect(active.id, state) {
        while (state == "ACTIVE") { now = System.currentTimeMillis(); delay(1000) }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = open, modifier = Modifier.weight(1f)) {
                Text("${active.title} · ${if (state == "DRAFT") "작성 중" else elapsed(
                    active.elapsed(now, SystemClock.elapsedRealtime(), deviceBootCount(context))
                )}", maxLines = 1)
            }
            if (state != "DRAFT") TextButton(onClick = { write {
                if (state == "PAUSED") repo.resume(active.id) else repo.pause(active.id)
            } }) { Text(if (state == "PAUSED") "재개" else "일시정지") }
            TextButton(onClick = { stop = true }) { Text("중단") }
        }
    }
    if (stop) Confirm("운동 중단", "현재 진행 중인 기록을 폐기하시겠습니까?", { stop = false },
        { write { repo.discard(active.id); stop = false } }, "중단")
}

@Composable
private fun HomeScreen(
    db: GymDatabase, routines: List<Workout>, history: List<Workout>, exercises: List<WorkoutExercise>, sets: List<WorkoutSet>,
    active: Workout?, open: (Workout) -> Unit, start: (Workout?) -> Unit, add: () -> Unit, more: (Workout) -> Unit
) {
    val options = LocalOptions.current
    val today = LocalDate.now()
    val first = today.with(TemporalAdjusters.previousOrSame(
        if (options["weekStart"] == "Sunday") DayOfWeek.SUNDAY else DayOfWeek.MONDAY
    ))
    val week = history.filter { it.date in first.toString()..today.toString() }
    val members = week.map { it.id }.toSet()
    val weeklyItems = exercises.filter { it.workoutId in members }.map { it.id }.toSet()
    val volume = sets.asSequence().filter { it.instanceId in weeklyItems && countsSet(it, options) }
        .sumOf { (it.weightMg ?: 0) / 1_000_000.0 * (it.reps ?: 0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("홈", style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(48.dp))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_gymnote), null, Modifier.size(31.dp))
                Text("GYMNOTE", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(48.dp))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for (widget in homeOrder(options).filter { homeVisible(it, options) }) when (widget) {
                "weekly" -> {
                    item {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                            Text("이번 주", style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                for (day in 0..6) {
                                    val date = first.plusDays(day.toLong())
                                    val checked = week.any { it.date == date.toString() }
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(listOf("월", "화", "수", "목", "금", "토", "일")[date.dayOfWeek.value - 1],
                                            style = MaterialTheme.typography.labelSmall)
                                        Text(if (checked) "●" else "○",
                                            color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            val unit = options["unit"] ?: "kg"
                            Text("${week.size}회  ·  ${week.sumOf { it.elapsedMs } / 60_000}분  ·  ${displayWeight((volume * 1_000_000).toLong(), unit)} $unit",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 5.dp))
                            WeeklyGoal(db, history, today)
                        }
                    }
                }
                "routines" -> {
                    item { Text("내 루틴", Modifier.padding(4.dp), style = MaterialTheme.typography.titleMedium) }
                    if (routines.isEmpty()) item { Text("저장된 루틴이 없습니다", Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall) }
                    items(routines, key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(6.dp))
                            .clickable { open(row) }.padding(start = 12.dp, end = 3.dp).heightIn(min = 61.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("ϟ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                            Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                                Text(row.title, fontWeight = FontWeight.SemiBold)
                                val recent = history.firstOrNull { it.routineId == row.id }
                                Text("${exercises.count { it.workoutId == row.id }}종목 · ${recent?.date ?: "기록 없음"}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { more(row) }) { Text("•••") }
                        }
                    }
                }
                "recent" -> {
                    item { Text("최근 운동", Modifier.padding(4.dp), style = MaterialTheme.typography.titleMedium) }
                    if (history.isEmpty()) item { Text("완료한 운동이 없습니다", Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall) }
                    items(history.take(4), key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.title, fontWeight = FontWeight.Medium)
                                Text(row.date, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { start(row) }) { Text("다시 시작") }
                        }
                    }
                }
                "goals" -> item(key = widget) { GoalSummary(db, compact = true) }
                "pr" -> item(key = widget) { HomeRecords(history, exercises, sets, today, options) }
                "body" -> item(key = widget) { HomeBody(db, today, options["unit"] ?: "kg") }
            }
        }
        if (active != null) {
            var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(active.id) { while (true) { clock = System.currentTimeMillis(); delay(1000) } }
            TextButton(onClick = { open(active) }, modifier = Modifier.fillMaxWidth()) {
                Text("${active.title}   ${if (active.status == "DRAFT") "작성 중" else elapsed(active.elapsed(clock, SystemClock.elapsedRealtime()))}   이어하기")
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Solid("ϟ 자유운동", { start(null) }, Modifier.weight(1f))
            OutlinedButton(onClick = add, modifier = Modifier.weight(1f), shape = RoundedCornerShape(7.dp)) { Text("＋ 추가") }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun OverviewScreen(
    row: Workout, items: List<WorkoutExercise>, sets: List<WorkoutSet>, back: () -> Unit,
    open: (WorkoutExercise) -> Unit, add: () -> Unit, primary: () -> Unit, stop: () -> Unit,
    rename: (String) -> Unit, routine: Boolean, pause: () -> Unit,
    place: String, choosePlace: (() -> Unit)?,
    move: (WorkoutExercise, Int) -> Unit, link: (WorkoutExercise) -> Unit,
    remove: (WorkoutExercise) -> Unit, replace: (WorkoutExercise) -> Unit
) {
    var more by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    var itemOptions by remember { mutableStateOf<WorkoutExercise?>(null) }
    var confirmItem by remember { mutableStateOf<Pair<WorkoutExercise, Boolean>?>(null) }
    var revealed by rememberSaveable(row.id) { mutableStateOf<String?>(null) }
    val editable = row.status != "PAUSED"
    val dismissSwipe = if (revealed == null) Modifier else Modifier.pointerInput(revealed) {
        detectTapGestures { revealed = null }
    }
    BackHandler(revealed != null) { revealed = null }
    Column(Modifier.fillMaxSize().then(dismissSwipe)) {
        TitleBar(row.title, back) { TextButton(onClick = { more = true }) { Text("•••") } }
        LazyColumn(Modifier.weight(1f)) {
            item {
                MuscleMap(items.flatMap { muscles(it.primaryMuscle) }.toSet(), items.flatMap { muscles(it.secondaryMuscle) }.toSet(),
                    Modifier.padding(vertical = 8.dp))
                if (row.memo.isNotBlank()) Text(row.memo, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
                if (choosePlace != null) TextButton(onClick = choosePlace, modifier = Modifier.padding(start = 8.dp)) { Text(place) }
                else if (row.gymId != null) Text(place, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            }
            items(items, key = { it.id }) { item ->
                val itemSets = sets.filter { it.instanceId == item.id }
                val swipeState = rememberSwipeToDismissBoxState(confirmValueChange = { target ->
                    if (target == SwipeToDismissBoxValue.EndToStart && editable && !ordering) revealed = item.id
                    false
                })
                SwipeToDismissBox(swipeState, backgroundContent = {}, enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = editable && !ordering && revealed != item.id) {
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable {
                        if (revealed != null) revealed = null else open(item)
                    }.padding(horizontal = 16.dp, vertical = 7.dp).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (item.groupId != null) Box(
                            Modifier.padding(end = 5.dp).width(3.dp).height(40.dp).background(MaterialTheme.colorScheme.primary)
                        )
                        Badge(if (row.status == "ACTIVE" || row.status == "PAUSED") "${itemSets.count { it.done }}/${itemSets.size}"
                            else item.primaryMuscle.take(2).ifBlank { "G" }, itemSets.isNotEmpty() && itemSets.all { it.done })
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(item.nameKo, fontWeight = FontWeight.SemiBold)
                            Text(item.primaryMuscle, style = MaterialTheme.typography.bodySmall)
                        }
                        if (revealed == item.id) {
                            TextButton(onClick = {
                                revealed = null
                                if (itemSets.any { it.done }) confirmItem = item to true else replace(item)
                            }) { Text("대체") }
                            TextButton(onClick = {
                                revealed = null
                                confirmItem = item to false
                            }) { Text("제거", color = MaterialTheme.colorScheme.error) }
                        } else if (ordering) {
                            TextButton(onClick = { move(item, -1) }) { Text("↑") }
                            TextButton(onClick = { move(item, 1) }) { Text("↓") }
                            Box(Modifier.size(44.dp).pointerInput(item.id) {
                                var drag = 0f
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { drag = 0f },
                                    onDragEnd = {
                                        val steps = (drag / 56.dp.toPx()).toInt()
                                        if (steps != 0) move(item, steps)
                                    },
                                    onDrag = { change, amount -> change.consume(); drag += amount.y }
                                )
                            }, contentAlignment = Alignment.Center) { Text("≡") }
                        } else if (editable) TextButton(onClick = { itemOptions = item }) { Text("•••") }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (items.isNotEmpty()) Solid(
                if (row.status in listOf("ACTIVE", "PAUSED")) "운동 완료" else "▶ 시작", primary, Modifier.weight(1f)
            )
            if (items.isEmpty()) Solid("＋ 운동 추가", add, Modifier.fillMaxWidth())
            else OutlinedButton(onClick = add, modifier = Modifier.weight(1f), shape = RoundedCornerShape(7.dp)) {
                Text("＋ 운동 추가")
            }
        }
    }
    if (more) Options(row.title, { more = false }) {
        PickLine("이름 수정", { more = false; naming = true })
        if (editable) PickLine(if (ordering) "순서 변경 완료" else "운동 순서 변경", {
            revealed = null
            ordering = !ordering
            more = false
        })
        if (row.status in listOf("ACTIVE", "PAUSED")) PickLine(
            if (row.status == "PAUSED") "재개" else "일시정지", { more = false; pause() }
        )
        if (!routine) PickLine("운동 중단", { more = false; stop() })
    }
    if (naming) EditText("이름 수정", row.title, { naming = false }) { title -> rename(title); naming = false }
    itemOptions?.let { item ->
        Options(item.nameKo, { itemOptions = null }) {
            PickLine(if (item.groupId == null) "다음 운동과 슈퍼세트" else "슈퍼세트 연결 해제", {
                link(item)
                itemOptions = null
            })
            PickLine("운동 순서 변경", { itemOptions = null; ordering = true })
            PickLine("운동 대체", {
                itemOptions = null
                if (sets.any { it.instanceId == item.id && it.done }) confirmItem = item to true else replace(item)
            })
            PickLine("운동 제거", { itemOptions = null; confirmItem = item to false })
        }
    }
    confirmItem?.let { (item, replacement) ->
        val action = if (replacement) "대체" else "제거"
        Confirm("운동 $action", "${item.nameKo}의 세트 입력값이 현재 운동에서 삭제됩니다.", { confirmItem = null }, {
            confirmItem = null
            if (replacement) replace(item) else remove(item)
        }, action)
    }
}

internal fun countsSet(row: WorkoutSet, options: Map<String, String>): Boolean =
    row.done && (row.type != "웜업" || options["includeWarmup"] == "true") &&
        (row.type != "드랍" || options["includeDrop"] != "false")
