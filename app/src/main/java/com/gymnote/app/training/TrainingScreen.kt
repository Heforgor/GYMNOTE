package com.gymnote.app.training

import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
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
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.gymLocale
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
    val exerciseRemovedLabel = gymString(R.string.exercise_removed)
    val undoRemoveLabel = gymString(R.string.exercise_undo_remove)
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
                    TitleBar(gymString(R.string.load_from_history), ::back)
                    LazyColumn {
                        if (history.isEmpty()) item { Text(gymString(R.string.no_workouts), Modifier.padding(16.dp)) }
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
                        place = gyms.find { it.id == row.gymId }?.name ?: gymString(R.string.no_location),
                        choosePlace = { choosePlace = true }.takeIf { row.status == "DRAFT" && gyms.isNotEmpty() },
                        move = { exercise, offset -> write { edits.move(exercise, offset) } },
                        link = { exercise -> write { edits.link(exercise) } },
                        remove = { exercise -> write {
                            val deleted = edits.remove(exercise)
                            if (deleted != null) {
                                val undo = withTimeoutOrNull(8_000) {
                                    deletedExerciseNotice.showSnackbar(exerciseRemovedLabel, undoRemoveLabel,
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
                        add = { returnPage = "sets"; page = "pick-overview" },
                        replace = { replacingId = current.id; returnPage = "sets"; page = "replace-exercise" }
                    )
                }
                "result" -> workoutId?.let { WorkoutResultScreen(db, it, ::back) }
            }
        }
        SnackbarHost(deletedExerciseNotice)
    }

    if (homeMenu) Options(gymString(R.string.add_routine), { homeMenu = false }) {
        PickLine(gymString(R.string.create_routine), { homeMenu = false; page = "pick-routine" })
        PickLine(gymString(R.string.load_from_history), { homeMenu = false; page = "from-history" })
    }
    if (routine != null && editRoutine.isBlank()) Options(routine.title, { routineMenuId = null }) {
        PickLine(gymString(R.string.rename), { editRoutine = "name" })
        PickLine(gymString(R.string.routine_note), { editRoutine = "memo" })
        PickLine(gymString(R.string.duplicate), {
            write { repo.copyRoutine(routine.id, "${routine.title} 복사"); routineMenuId = null }
        })
        PickLine(gymString(R.string.delete), { editRoutine = "delete" })
    }
    if (routine != null) when (editRoutine) {
        "name", "memo" -> {
            val isMemo = editRoutine == "memo"
            EditText(gymString(if (isMemo) R.string.routine_note else R.string.rename),
                if (isMemo) routine.memo else routine.title, { editRoutine = "" }, allowBlank = isMemo) { value ->
                write {
                    edits.changeWorkout(routine.id) { if (isMemo) it.copy(memo = value) else it.copy(title = value) }
                    editRoutine = ""
                    routineMenuId = null
                }
            }
        }
        "delete" -> Confirm(gymString(R.string.delete_routine), gymString(R.string.delete_routine_prompt), { editRoutine = "" }, {
            write { repo.setDeleted(routine.id, true); editRoutine = ""; routineMenuId = null }
        }, gymString(R.string.delete))
    }
    when (confirm) {
        "start" -> Confirm(gymString(R.string.start_workout), gymString(R.string.start_prompt), { confirm = "" }, {
            val id = workoutId
            if (id != null) write {
                repo.start(id)
                confirm = ""
                repo.dao.items(id).firstOrNull()?.let(::selectItem)
            }
        }, gymString(R.string.start_button))
        "discard" -> Confirm(gymString(R.string.stop_workout), gymString(R.string.stop_prompt), { confirm = "" }, {
            workoutId?.let { id -> write { repo.discard(id); confirm = ""; page = "home" } }
        }, gymString(R.string.stop_button))
        "replace-session" -> AlertDialog(
            onDismissRequest = { confirm = "" }, title = { Text(gymString(R.string.in_progress)) },
            text = { Text(gymString(R.string.switch_prompt, active?.title.orEmpty())) },
            confirmButton = { TextButton(onClick = {
                confirm = ""
                active?.let(::openWorkout)
            }) { Text(gymString(R.string.resume_workout)) } },
            dismissButton = { TextButton(onClick = { confirm = "replace-confirm" }) { Text(gymString(R.string.switch_workout)) } }
        )
        "replace-confirm" -> Confirm(gymString(R.string.stop_workout), gymString(R.string.switch_confirm), { confirm = "" }, {
            write {
                active?.let { repo.discard(it.id) }
                val source = workouts.find { it.id == selectedSource }
                workoutId = repo.createDraft(source?.title ?: defaultTitle(), source?.id)
                confirm = ""
                page = "overview"
            }
        }, gymString(R.string.new_workout))
        "finish" -> selected?.let { row ->
            val count = sessionSets.count { it.done }
            AlertDialog(onDismissRequest = { confirm = "" }, title = { Text(gymString(R.string.finish_workout)) }, text = {
                Column {
                    Text(if (count == 0) gymString(R.string.finish_empty)
                        else gymString(R.string.finish_with_sets, count))
                    if (row.routineId == null) Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(makeRoutine, { makeRoutine = it })
                        Text(gymString(R.string.make_routine))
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
            } }) { Text(gymString(R.string.save)) } }, dismissButton = { TextButton(onClick = { confirm = "" }) { Text(gymString(R.string.cancel)) } })
        }
    }
    if (choosePlace) Options(gymString(R.string.workout_location), { choosePlace = false }) {
        (listOf(null to gymString(R.string.no_location)) + gyms.map { it.id to it.name }).forEach { (id, name) ->
            PickLine(name, {
                workoutId?.let { workout -> write {
                    edits.changeWorkout(workout) { it.copy(gymId = id) }
                    choosePlace = false
                } }
            })
        }
    }
    if (changes.isNotEmpty() && selected != null) Options(gymString(R.string.update_routine), { changes = emptyList() }) {
        changes.forEach { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) }
        Text(gymString(R.string.update_routine_prompt),
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        PickLine(gymString(R.string.update_existing), { write { repo.updateRoutineFromWorkout(selected.id); changes = emptyList() } })
        PickLine(gymString(R.string.save_new_routine), { write { repo.copyRoutine(selected.id, selected.title); changes = emptyList() } })
        PickLine(gymString(R.string.keep_routine), { changes = emptyList() })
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
                Text("${active.title} · ${if (state == "DRAFT") gymString(R.string.workout_drafting) else elapsed(
                    active.elapsed(now, SystemClock.elapsedRealtime(), deviceBootCount(context))
                )}", maxLines = 1)
            }
            if (state != "DRAFT") TextButton(onClick = { write {
                if (state == "PAUSED") repo.resume(active.id) else repo.pause(active.id)
            } }) { Text(gymString(if (state == "PAUSED") R.string.workout_resume_action else R.string.workout_pause_action)) }
            TextButton(onClick = { stop = true }) { Text(gymString(R.string.stop_button)) }
        }
    }
    if (stop) Confirm(gymString(R.string.stop_workout), gymString(R.string.discard_prompt), { stop = false },
        { write { repo.discard(active.id); stop = false } }, gymString(R.string.stop_button))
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
            Text(gymString(R.string.home), style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(48.dp))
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
                            Text(gymString(R.string.weekly), style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                for (day in 0..6) {
                                    val date = first.plusDays(day.toLong())
                                    val checked = week.any { it.date == date.toString() }
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, gymLocale(options["language"])),
                                            style = MaterialTheme.typography.labelSmall)
                                        Text(if (checked) "●" else "○",
                                            color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            val unit = options["unit"] ?: "kg"
                            Text(gymString(R.string.weekly_stats, week.size, week.sumOf { it.elapsedMs } / 60_000,
                                displayWeight((volume * 1_000_000).toLong(), unit), unit),
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 5.dp))
                            WeeklyGoal(db, history, today)
                        }
                    }
                }
                "routines" -> {
                    item { Text(gymString(R.string.routines), Modifier.padding(4.dp), style = MaterialTheme.typography.titleMedium) }
                    if (routines.isEmpty()) item { Text(gymString(R.string.no_routines), Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall) }
                    items(routines, key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(6.dp))
                            .clickable { open(row) }.padding(start = 12.dp, end = 3.dp).heightIn(min = 61.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("ϟ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge)
                            Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                                Text(row.title, fontWeight = FontWeight.SemiBold)
                                val recent = history.firstOrNull { it.routineId == row.id }
                                Text(gymString(R.string.exercise_count_summary,
                                    exercises.count { it.workoutId == row.id }, recent?.date ?: gymString(R.string.no_records)),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { more(row) }) { Text("•••") }
                        }
                    }
                }
                "recent" -> {
                    item { Text(gymString(R.string.recent), Modifier.padding(4.dp), style = MaterialTheme.typography.titleMedium) }
                    if (history.isEmpty()) item { Text(gymString(R.string.no_workouts), Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall) }
                    items(history.take(4), key = { it.id }) { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.title, fontWeight = FontWeight.Medium)
                                Text(row.date, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { start(row) }) { Text(gymString(R.string.restart_workout)) }
                        }
                    }
                }
                "goals" -> item(key = widget) { GoalSummary(db, compact = true) }
                "pr" -> item(key = widget) { HomeRecords(history, exercises, sets, today, options) }
                "body" -> item(key = widget) { HomeBody(db, today, options["unit"] ?: "kg") }
                "recovery" -> item(key = widget) { HomeRecovery(history, exercises, sets, options) }
            }
        }
        if (active != null) {
            var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(active.id) { while (true) { clock = System.currentTimeMillis(); delay(1000) } }
            TextButton(onClick = { open(active) }, modifier = Modifier.fillMaxWidth()) {
                val status = if (active.status == "DRAFT") gymString(R.string.workout_draft)
                else elapsed(active.elapsed(clock, SystemClock.elapsedRealtime()))
                Text("${active.title}   $status   ${gymString(R.string.resume_workout)}")
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Solid(gymString(R.string.free_workout), { start(null) }, Modifier.weight(1f))
            OutlinedButton(onClick = add, modifier = Modifier.weight(1f), shape = RoundedCornerShape(7.dp)) { Text(gymString(R.string.add)) }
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
    var visualItem by remember { mutableStateOf<WorkoutExercise?>(null) }
    val visuals = rememberExerciseVisuals()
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
                        ExerciseThumbnail(visuals[item.exerciseId], 40.dp)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(item.displayName(), fontWeight = FontWeight.SemiBold)
                            Text(displayMuscles(item.primaryMuscle), style = MaterialTheme.typography.bodySmall)
                            ExerciseVisualCredit(visuals[item.exerciseId])
                        }
                        if (row.status == "ACTIVE" || row.status == "PAUSED") {
                            Badge("${itemSets.count { it.done }}/${itemSets.size}", itemSets.isNotEmpty() && itemSets.all { it.done })
                        }
                        if (revealed == item.id) {
                            TextButton(onClick = {
                                revealed = null
                                if (itemSets.any { it.done }) confirmItem = item to true else replace(item)
                            }) { Text(gymString(R.string.replace)) }
                            TextButton(onClick = {
                                revealed = null
                                confirmItem = item to false
                            }) { Text(gymString(R.string.remove), color = MaterialTheme.colorScheme.error) }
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
                if (row.status in listOf("ACTIVE", "PAUSED")) gymString(R.string.finish_workout) else gymString(R.string.start_icon), primary, Modifier.weight(1f)
            )
            if (items.isEmpty()) Solid(gymString(R.string.add_exercises), add, Modifier.fillMaxWidth())
            else OutlinedButton(onClick = add, modifier = Modifier.weight(1f), shape = RoundedCornerShape(7.dp)) {
                Text(gymString(R.string.add_exercises))
            }
        }
    }
    if (more) Options(row.title, { more = false }) {
        PickLine(gymString(R.string.rename), { more = false; naming = true })
        if (editable) PickLine(if (ordering) gymString(R.string.reorder_done) else gymString(R.string.reorder), {
            revealed = null
            ordering = !ordering
            more = false
        })
        if (row.status in listOf("ACTIVE", "PAUSED")) PickLine(
            gymString(if (row.status == "PAUSED") R.string.workout_resume_action else R.string.workout_pause_action), { more = false; pause() }
        )
        if (!routine) PickLine(gymString(R.string.stop_workout), { more = false; stop() })
    }
    if (naming) EditText(gymString(R.string.rename), row.title, { naming = false }) { title -> rename(title); naming = false }
    itemOptions?.let { item ->
        Options(item.displayName(), { itemOptions = null }) {
            PickLine(gymString(R.string.exercise_visual), { itemOptions = null; visualItem = item })
            PickLine(gymString(if (item.groupId == null) R.string.link_next_superset else R.string.unlink_superset), {
                link(item)
                itemOptions = null
            })
            PickLine(gymString(R.string.reorder), { itemOptions = null; ordering = true })
            PickLine(gymString(R.string.replace_exercise), {
                itemOptions = null
                if (sets.any { it.instanceId == item.id && it.done }) confirmItem = item to true else replace(item)
            })
            PickLine(gymString(R.string.remove_exercise), { itemOptions = null; confirmItem = item to false })
        }
    }
    visualItem?.let { item ->
        Options(item.displayName(), { visualItem = null }) {
            ExerciseVisualPreview(visuals[item.exerciseId], item.exerciseId, item.displayName())
        }
    }
    confirmItem?.let { (item, replacement) ->
        val action = gymString(if (replacement) R.string.replace else R.string.remove)
        Confirm(gymString(if (replacement) R.string.replace_exercise else R.string.remove_exercise),
            gymString(R.string.remove_exercise_prompt, item.displayName()), { confirmItem = null }, {
            confirmItem = null
            if (replacement) replace(item) else remove(item)
        }, action)
    }
}

internal fun countsSet(row: WorkoutSet, options: Map<String, String>): Boolean =
    row.done && (row.type != "웜업" || options["includeWarmup"] == "true") &&
        (row.type != "드랍" || options["includeDrop"] != "false")
