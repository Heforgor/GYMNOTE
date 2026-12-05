package com.gymnote.app.training

import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import com.gymnote.app.ui.ScreenMotion
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.fadeOnChange
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.history.WorkoutResultScreen
import com.gymnote.app.preferences.homeOrder
import com.gymnote.app.preferences.homeVisible
import com.gymnote.app.metrics.GoalSummary
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.GymHomeAccent
import com.gymnote.app.ui.GymHomeBackground
import com.gymnote.app.ui.GymHomeSecondary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

@Composable
fun TrainingScreen(
    db: GymDatabase, resumeSignal: Int = 0, onResumeHandled: () -> Unit = {},
    onEnterWeight: (String) -> Unit = {}, resumeIntoSets: Boolean = false, onFocusChange: (Boolean) -> Unit
) {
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
    var stopRequest by remember { mutableStateOf<WorkoutStopRequest?>(null) }
    var replacingId by rememberSaveable { mutableStateOf<String?>(null) }
    var changes by remember { mutableStateOf(emptyList<String>()) }
    var prBanner by remember { mutableStateOf<String?>(null) }
    val deletedExerciseNotice = remember { SnackbarHostState() }
    val exerciseRemovedLabel = gymString(R.string.exercise_removed)
    val undoRemoveLabel = gymString(R.string.exercise_undo_remove)
    var choosePlace by remember { mutableStateOf(false) }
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
        if (resumeSignal != 0 && active != null) {
            openWorkout(active)
            if (resumeIntoSets && active.activeInstanceId != null) page = "sets"
            onResumeHandled()
        }
    }
    fun create(source: Workout?) {
        if (active != null) {
            stopRequest = WorkoutStopRequest(active.id, replace = true, sourceId = source?.id)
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
        ScreenMotion(page, Modifier.weight(1f).fillMaxWidth(),
            direction = { old, new -> if (new == "home" || (new == "overview" && old != "home")) -1 else 1 },
        ) { screen ->
            when (screen) {
                "home" -> HomeScreen(db, routines, history, items, rows, active,
                    ::openWorkout, ::create, { homeMenu = true }, { routineMenuId = it.id },
                    saveSort = { sort -> write { repo.dao.save(Setting("homeRoutineSort", sort.key)) } },
                    saveCustomOrder = { ids -> write {
                        db.withTransaction {
                            repo.dao.save(Setting("homeRoutineOrder", ids.joinToString(",")))
                            repo.dao.save(Setting("homeRoutineSort", HomeRoutineSort.Custom.key))
                        }
                    } }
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
                    OverviewScreen(row, sessionItems, sessionSets, ::back, { exercise ->
                        if (row.routineId == null && row.status == "DRAFT" && row.activeSlot == 1) confirm = "start"
                        else selectItem(exercise)
                    },
                        add = { returnPage = page; page = "pick-overview" },
                        primary = {
                            when (row.status) {
                                "ROUTINE" -> create(row)
                                "DRAFT" -> confirm = "start"
                                else -> { makeRoutine = false; confirm = "finish" }
                            }
                        },
                        stop = { stopRequest = WorkoutStopRequest(row.id) },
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
                        nextExercise = {
                            val index = sessionItems.indexOfFirst { it.id == current.id }
                            val next = sessionItems.getOrNull(index + 1)
                            if (next == null) page = "overview" else selectItem(next)
                        },
                        previous = {
                            sessionItems.getOrNull(sessionItems.indexOfFirst { it.id == current.id } - 1)?.let(::selectItem)
                        },
                        selectItem = { id -> sessionItems.find { it.id == id }?.let(::selectItem) },
                        notifyPr = { prBanner = it },
                        add = { returnPage = "sets"; page = "pick-overview" },
                        replace = { replacingId = current.id; returnPage = "sets"; page = "replace-exercise" },
                        stop = { stopRequest = WorkoutStopRequest(selected.id) }
                    )
                }
                "result" -> workoutId?.let { WorkoutResultScreen(db, it, ::back, onEnterWeight) }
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
        "start" -> selected?.let { row ->
            val close = { confirm = "" }
            val start = {
                write {
                    repo.start(row.id)
                    val first = repo.dao.items(row.id).firstOrNull()
                    confirm = ""
                    first?.let(::selectItem)
                }
            }
            if (row.routineId == null) FreeWorkoutStartDialog(close, start)
            else Confirm(gymString(R.string.start_workout), gymString(R.string.start_prompt), close, start,
                gymString(R.string.start_button))
        }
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
                if (!saved) return@write
                confirm = ""
                page = "result"
                if (makeRoutine) repo.copyRoutine(row.id, row.title)
                changes = differences
            } }) { Text(gymString(R.string.save)) } }, dismissButton = { TextButton(onClick = { confirm = "" }) { Text(gymString(R.string.cancel)) } })
        }
    }
    stopRequest?.let { request ->
        WorkoutStopDialog(close = { stopRequest = null }) {
            stopRequest = null
            write {
                repo.discard(request.workoutId)
                page = "home"
                if (request.replace) {
                    val source = workouts.find { it.id == request.sourceId }
                    workoutId = repo.createDraft(source?.title ?: defaultTitle(), source?.id)
                    itemId = null
                    page = "overview"
                }
            }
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

private data class WorkoutStopRequest(val workoutId: String, val replace: Boolean = false, val sourceId: String? = null)

@Composable
internal fun SessionMiniBar(db: GymDatabase, active: Workout, open: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val repo = remember(db, context) { GymRepository(db, boot = { deviceBootCount(context) }) }
    val write = rememberWrite()
    var stop by remember(active.id) { mutableStateOf(false) }

    ActiveWorkoutBar(active, open, toggle = {
        if (active.status == "DRAFT") open()
        else write {
            if (active.status == "PAUSED") repo.resume(active.id) else repo.pause(active.id)
        }
    }, stop = { stop = true })
    if (stop) WorkoutStopDialog(close = { stop = false }) {
        stop = false
        write { repo.discard(active.id) }
    }
}

@Composable
private fun HomeScreen(
    db: GymDatabase, routines: List<Workout>, history: List<Workout>, exercises: List<WorkoutExercise>, sets: List<WorkoutSet>,
    active: Workout?, open: (Workout) -> Unit, start: (Workout?) -> Unit, add: () -> Unit, more: (Workout) -> Unit,
    saveSort: (HomeRoutineSort) -> Unit, saveCustomOrder: (List<String>) -> Unit
) {
    val options = LocalOptions.current
    val type = MaterialTheme.typography
    val sort = HomeRoutineSort.fromKey(options["homeRoutineSort"])
    val customOrder = remember(options["homeRoutineOrder"]) { options["homeRoutineOrder"].orEmpty().split(',') }
    var showSort by rememberSaveable { mutableStateOf(false) }
    var showSummaryChoices by rememberSaveable { mutableStateOf(false) }
    var editOrder by rememberSaveable { mutableStateOf(false) }
    var showSummary by rememberSaveable { mutableStateOf(true) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var showWidgets by rememberSaveable { mutableStateOf(false) }
    var showListMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val routineHistory = remember(history) { history.filter { it.routineId != null }.groupBy { it.routineId } }
    val routineExercises = remember(exercises) { exercises.groupBy { it.workoutId } }
    val warmup = options["includeWarmup"] == "true"
    val drop = options["includeDrop"] != "false"
    val orderedRoutines = remember(routines, routineHistory, exercises, sets, sort, customOrder, warmup, drop) {
        orderHomeRoutines(routines, routineHistory, exercises, sets, sort, customOrder, options)
    }
    val widgets = homeOrder(options).filter { it != "recent" && homeVisible(it, options) }

    if (showSort) HomeRoutineSortSheet(sort, { showSort = false }) { selected ->
        saveSort(selected)
        showSort = false
    }
    if (showSummaryChoices) HomeRoutineChoiceSheet(
        title = R.string.routine_summary,
        choices = listOf(HomeRoutineChoice(R.string.routine_summary), HomeRoutineChoice(R.string.routine_compact)),
        selectedIndex = if (showSummary) 0 else 1,
        close = { showSummaryChoices = false },
        select = { index ->
            showSummary = index == 0
            showSummaryChoices = false
        }
    )
    if (editOrder) {
        val customRoutines = remember(routines, customOrder) { orderCustomRoutines(routines, customOrder) }
        HomeRoutineOrderSheet(customRoutines, { editOrder = false }) { ids ->
            saveCustomOrder(ids)
            editOrder = false
        }
    }

    Column(
        Modifier.fillMaxSize().background(GymHomeBackground)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) {
                    scope.launch { listState.animateScrollToItem(0) }
                }.padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(gymString(R.string.home), color = Color.White,
                    style = type.headlineMedium, fontWeight = FontWeight.Bold)
            }
            Box {
                val label = gymString(R.string.routine_list_menu)
                IconButton(onClick = {
                    if (widgets.isEmpty()) editOrder = true else showListMenu = true
                }) {
                    HomeLayoutIcon(false, GymHomeSecondary, Modifier.size(25.dp)
                        .semantics { contentDescription = label })
                }
                DropdownMenu(expanded = showListMenu, onDismissRequest = { showListMenu = false },
                    containerColor = Color(0xFF202020)) {
                    DropdownMenuItem(text = { Text(gymString(R.string.routine_order_edit), color = Color.White) },
                        onClick = { showListMenu = false; editOrder = true })
                    DropdownMenuItem(text = { Text(gymString(R.string.home_optional_widgets), color = Color.White) },
                        onClick = {
                            showListMenu = false
                            showWidgets = !showWidgets
                            scope.launch {
                                val widgetStart = orderedRoutines.size.coerceAtLeast(1) + 1
                                listState.animateScrollToItem(if (showWidgets) widgetStart else 0)
                            }
                        })
                }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (grid) 2 else 1),
            modifier = Modifier.weight(1f).fillMaxWidth().fadeOnChange(grid, GymMotion.tab),
            state = listState,
            contentPadding = PaddingValues(start = 13.dp, end = 13.dp, top = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text(gymString(R.string.routines), Modifier.padding(start = 4.dp),
                        style = type.headlineLarge.copy(fontSize = 30.sp, lineHeight = 39.sp),
                        color = Color.White, fontWeight = FontWeight.ExtraBold)
                    Row(
                        Modifier.fillMaxWidth().padding(start = 8.dp, top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                            HomeDropdownTrigger(sort.label) { showSort = true }
                            HomeDropdownTrigger(
                                if (showSummary) R.string.routine_summary else R.string.routine_compact
                            ) { showSummaryChoices = true }
                        }
                        RoutineLayoutToggle(grid) { grid = it }
                    }
                }
            }
            if (orderedRoutines.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(gymString(R.string.no_routines), Modifier.padding(horizontal = 6.dp),
                    style = type.bodyMedium, color = GymHomeSecondary)
            }
            items(orderedRoutines, key = { it.id }) { row ->
                val primaryMuscles = routineExercises[row.id].orEmpty()
                    .flatMap { muscles(it.primaryMuscle) }.distinct().take(2)
                val records = routineHistory[row.id].orEmpty()
                val subtitle = if (sort == HomeRoutineSort.Recent) {
                    records.maxOfOrNull { it.date } ?: gymString(R.string.no_records)
                } else gymString(R.string.routine_frequency_count, records.size)
                RoutineTile(row.title, primaryMuscles, subtitle, grid, showSummary, { open(row) }, { more(row) })
            }
            if (showWidgets) for (widget in widgets) when (widget) {
                "goals" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { GoalSummary(db, compact = true) }
                "pr" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { HomeRecords(history, exercises, sets, LocalDate.now(), options) }
                "body" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { HomeBody(db, LocalDate.now(), options["unit"] ?: "kg") }
                "recovery" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { HomeRecovery(history, exercises, sets, options) }
            }
        }
        if (active == null || active.status == "DRAFT") Row(
            Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, top = 4.dp, bottom = 15.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val shape = RoundedCornerShape(16.dp)
            val button = Modifier.weight(1f).heightIn(min = 58.dp)
            val labelStyle = type.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Button(
                onClick = { start(null) }, modifier = button, shape = shape,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GymHomeAccent, contentColor = Color.Black)
            ) {
                HomeLogo(Color.Black, Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(gymString(R.string.home_free_workout), style = labelStyle)
            }
            Button(
                onClick = add, modifier = button, shape = shape,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
            ) {
                Canvas(Modifier.size(23.dp)) {
                    val inset = 3.dp.toPx()
                    val width = 3.dp.toPx()
                    drawLine(Color.Black, Offset(inset, center.y), Offset(size.width - inset, center.y), width, cap = StrokeCap.Round)
                    drawLine(Color.Black, Offset(center.x, inset), Offset(center.x, size.height - inset), width, cap = StrokeCap.Round)
                }
                Spacer(Modifier.width(10.dp))
                Text(gymString(R.string.home_add), style = labelStyle)
            }
        }
    }
}

@Composable
private fun RoutineTile(
    title: String, muscles: List<String>, subtitle: String, grid: Boolean, summary: Boolean,
    open: () -> Unit, more: () -> Unit
) {
    val type = MaterialTheme.typography
    val menuLabel = gymString(R.string.routine_more, title)
    Surface(onClick = open, color = Color(0xFF171717), shape = RoundedCornerShape(18.dp)) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = if (summary || grid) 107.dp else 76.dp)
                .padding(start = if (grid) 12.dp else 18.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (grid) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    HomeLogo(GymHomeAccent, Modifier.size(27.dp))
                    RoutineMenu(menuLabel, more)
                }
                RoutineText(title, muscles, subtitle, summary, type.titleMedium)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HomeLogo(GymHomeAccent, Modifier.size(34.dp))
                    Column(Modifier.weight(1f).padding(start = 19.dp, end = 4.dp)) {
                        RoutineText(title, muscles, subtitle, summary,
                            type.titleLarge.copy(fontSize = 22.sp, lineHeight = 29.sp))
                    }
                    RoutineMenu(menuLabel, more)
                }
            }
        }
    }
}

@Composable
private fun RoutineText(
    title: String, muscles: List<String>, subtitle: String, summary: Boolean, titleStyle: TextStyle
) {
    val type = MaterialTheme.typography
    Text(title, style = titleStyle, color = Color.White, fontWeight = FontWeight.ExtraBold,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (summary && muscles.isNotEmpty()) {
        Text(displayMuscles(muscles.joinToString(", ")), Modifier.padding(top = 2.dp),
            style = type.bodyLarge, fontWeight = FontWeight.Bold, color = GymHomeAccent)
    }
    Text(subtitle, Modifier.padding(top = 2.dp), style = type.bodyLarge, color = GymHomeSecondary)
}

@Composable
private fun RoutineMenu(label: String, more: () -> Unit) {
    IconButton(onClick = more) {
        Canvas(Modifier.size(19.dp).semantics { contentDescription = label }) {
            for (index in 1..3) {
                drawCircle(GymHomeSecondary, radius = 2.2.dp.toPx(),
                    center = Offset(size.width * (index - 0.5f) / 3, size.height / 2))
            }
        }
    }
}

@Composable
private fun ActiveWorkoutBar(workout: Workout, open: () -> Unit, toggle: () -> Unit, stop: () -> Unit) {
    val context = LocalContext.current
    val boot = remember(context) { deviceBootCount(context) }
    var clock by remember(workout.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(workout.id, workout.status) {
        while (workout.status == "ACTIVE") {
            clock = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    val type = MaterialTheme.typography
    val d = WorkoutDesign
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = GymHomeAccent)
        Row(Modifier.fillMaxWidth().heightIn(min = d.homeWorkoutBarHeight)
            .padding(horizontal = d.homeWorkoutBarInset), verticalAlignment = Alignment.CenterVertically) {
            val openLabel = gymString(R.string.resume_workout)
            HomeLogo(GymHomeSecondary, Modifier.size(d.homeWorkoutLogo)
                .clickable(onClick = open).semantics { contentDescription = openLabel })
            Column(Modifier.weight(1f).padding(start = d.homeWorkoutGap).clickable(onClick = open)) {
                Text(workout.title, Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE), color = Color.White, style = type.titleMedium, fontWeight = FontWeight.Bold,
                    maxLines = 1, softWrap = false)
                val label = if (workout.status == "DRAFT") gymString(R.string.workout_draft)
                    else elapsed(workout.elapsed(clock, SystemClock.elapsedRealtime(), boot))
                Text(label, color = GymHomeSecondary, style = type.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = toggle) {
                val playing = workout.status == "ACTIVE"
                val label = gymString(when (workout.status) {
                    "ACTIVE" -> R.string.workout_pause_action
                    "PAUSED" -> R.string.workout_resume_action
                    else -> R.string.resume_workout
                })
                EntryMark(if (playing) "pause" else "play", Color.White,
                    Modifier.size(d.homeWorkoutIcon).semantics { contentDescription = label })
            }
            IconButton(onClick = stop) {
                val label = gymString(R.string.stop_button)
                EntryMark("stop", Color.White, Modifier.size(d.homeWorkoutIcon).semantics { contentDescription = label })
            }
        }
        HorizontalDivider(color = GymHomeAccent)
    }
}

@Composable
private fun HomeLogo(color: Color, modifier: Modifier) {
    Image(painterResource(R.drawable.ic_gymnote_mark), null, modifier, colorFilter = ColorFilter.tint(color))
}

@Composable
private fun RoutineLayoutToggle(grid: Boolean, selectGrid: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val border = Color(0xFF474747)
    Row(
        Modifier.height(48.dp).selectableGroup().drawBehind {
            val height = 34.dp.toPx()
            drawRoundRect(border, Offset(0.5.dp.toPx(), (size.height - height) / 2),
                Size(size.width - 1.dp.toPx(), height), CornerRadius(10.dp.toPx()),
                style = Stroke(1.dp.toPx()))
            drawLine(border, Offset(center.x, (size.height - height) / 2),
                Offset(center.x, (size.height + height) / 2), 1.dp.toPx())
        }.clip(shape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (isGrid in listOf(false, true)) {
            val selected = grid == isGrid
            val label = gymString(if (isGrid) R.string.routine_grid else R.string.routine_list)
            Box(
                Modifier.size(50.dp, 48.dp).selectable(selected, role = Role.RadioButton) { selectGrid(isGrid) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center
            ) {
                HomeLayoutIcon(isGrid, if (selected) GymHomeAccent else GymHomeSecondary, Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun HomeLayoutIcon(grid: Boolean, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.width / 24
        val width = 2.7f * unit
        if (grid) {
            drawRoundRect(ink, Offset(3 * unit, 4 * unit), Size(18 * unit, 16 * unit),
                CornerRadius(unit), style = Stroke(width))
            drawLine(ink, Offset(center.x, 4 * unit), Offset(center.x, 20 * unit), width)
            drawLine(ink, Offset(3 * unit, center.y), Offset(21 * unit, center.y), width)
        } else {
            for (index in 0..2) {
                val y = (5 + 7 * index) * unit
                drawCircle(ink, 1.9f * unit, Offset(3 * unit, y))
                drawLine(ink, Offset(9 * unit, y), Offset(21 * unit, y), width, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun HomeArrow(ink: Color) {
    Canvas(Modifier.size(width = 10.dp, height = 7.dp)) {
        drawPath(Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width / 2, size.height)
            close()
        }, ink)
    }
}

@Composable
private fun HomeDropdownTrigger(label: Int, open: () -> Unit) {
    Row(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = open),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(gymString(label), style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold, color = GymHomeSecondary)
        HomeArrow(GymHomeSecondary)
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
    val freeWorkout = row.routineId == null && row.activeSlot == 1
    val setsByExercise = remember(sets) { sets.groupBy { it.instanceId } }
    val d = WorkoutDesign
    Column(Modifier.fillMaxSize().then(dismissSwipe)
        .then(if (freeWorkout) Modifier.background(d.background) else Modifier)) {
        if (freeWorkout) FreeWorkoutHeader(row.title, back) { more = true }
        else TitleBar(row.title, back) { TextButton(onClick = { more = true }) { Text("•••") } }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (freeWorkout) d.rowSpacing else 0.dp)) {
            item {
                val loads = remember(items, setsByExercise) { workoutMuscleLoads(items, setsByExercise) }
                if (freeWorkout) WorkoutAnatomy(loads)
                else WorkoutAnatomy(loads, height = d.compactBodyHeight, showNote = false)
                val infoColor = if (freeWorkout) d.muted else LocalContentColor.current
                if (row.memo.isNotBlank()) Text(row.memo, Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = infoColor)
                if (choosePlace != null) TextButton(onClick = choosePlace, modifier = Modifier.padding(start = 8.dp)) {
                    Text(place, color = if (freeWorkout) d.accent else LocalContentColor.current)
                } else if (row.gymId != null) Text(place, Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = infoColor)
            }
            items(items, key = { it.id }) { item ->
                val itemSets = setsByExercise[item.id].orEmpty()
                val setAccent = when (itemSets.size) {
                    in 1..2 -> d.setCountLow
                    in 3..4 -> d.setCountMedium
                    0 -> d.muted
                    else -> d.accent
                }
                val swipeState = rememberSwipeToDismissBoxState(confirmValueChange = { target ->
                    if (target == SwipeToDismissBoxValue.EndToStart && editable && !ordering) revealed = item.id
                    false
                })
                SwipeToDismissBox(swipeState, backgroundContent = {}, enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = editable && !ordering && revealed != item.id) {
                    val card = RoundedCornerShape(d.rowCorner)
                    val container = if (freeWorkout) Modifier.padding(horizontal = d.cardInset)
                        .clip(card).background(d.cardBackground).border(d.cardBorderWidth, d.cardBorder, card)
                    else Modifier.background(MaterialTheme.colorScheme.surface)
                    Row(Modifier.fillMaxWidth().then(container).clickable {
                        if (revealed != null) revealed = null else open(item)
                    }.padding(horizontal = if (freeWorkout) d.cardContentInset else 16.dp,
                        vertical = if (freeWorkout) d.cardVerticalPadding else 7.dp)
                        .heightIn(min = if (freeWorkout) d.rowHeight else 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(d.countWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(itemSets.size.toString(), color = setAccent, fontWeight = d.countWeight,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = d.countSize, lineHeight = d.countSize * 1.1f))
                            Text(gymString(R.string.set), color = d.muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = d.countLabelSize))
                        }
                        if (!freeWorkout && item.groupId != null) Box(
                            Modifier.padding(end = 5.dp).width(3.dp).height(40.dp).background(MaterialTheme.colorScheme.primary)
                        )
                        ExerciseThumbnail(visuals[item.exerciseId], if (freeWorkout) d.thumbnail else 40.dp,
                            neutralizeBackdrop = freeWorkout)
                        Box(Modifier.padding(start = d.dividerGap).width(d.dividerWidth)
                            .height(d.dividerHeight).background(setAccent))
                        Column(Modifier.weight(1f).padding(start = if (freeWorkout) d.textGap else 10.dp)) {
                            if (freeWorkout) {
                                val type = MaterialTheme.typography
                                Text(item.displayName(), color = d.text, fontWeight = d.exerciseWeight,
                                    style = type.titleMedium.copy(fontSize = d.exerciseSize, lineHeight = d.exerciseSize * 1.25f))
                                val target = (muscles(item.primaryMuscle) + muscles(item.secondaryMuscle)).distinct()
                                if (target.isNotEmpty()) Text(displayMuscles(target.joinToString(", ")),
                                    Modifier.padding(top = d.muscleLabelGap), color = d.muted,
                                    style = type.bodySmall.copy(fontSize = d.muscleSize))
                            } else {
                                Text(item.displayName(), fontWeight = FontWeight.SemiBold)
                                Text(displayMuscles(item.primaryMuscle), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (!freeWorkout && (row.status == "ACTIVE" || row.status == "PAUSED")) {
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
                        } else if (editable) {
                            if (freeWorkout) FreeWorkoutMore { itemOptions = item }
                            else TextButton(onClick = { itemOptions = item }) { Text("•••") }
                        }
                    }
                }
            }
        }
        if (freeWorkout) FreeWorkoutActions(items.isNotEmpty(), row.status != "DRAFT", add = add, primary = primary)
        else Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
