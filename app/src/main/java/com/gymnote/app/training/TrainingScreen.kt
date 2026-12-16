package com.gymnote.app.training

import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.popupBackground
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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.gymnote.app.ui.pressScale
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import com.gymnote.app.metrics.DetailChoices
import com.gymnote.app.metrics.rememberWorkoutEnergyEstimator
import com.gymnote.app.metrics.workoutEnergyLabel
import kotlin.math.roundToInt
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import com.gymnote.app.metrics.ExerciseStatsPage
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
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
import com.gymnote.app.ui.currentGymResources
import com.gymnote.app.ui.exerciseName
import com.gymnote.app.ui.MenuIcon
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
    var starting by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf("") }
    var makeRoutine by rememberSaveable { mutableStateOf(false) }
    var homeMenu by remember { mutableStateOf(false) }
    var routineMenuId by rememberSaveable { mutableStateOf<String?>(null) }
    var editRoutine by rememberSaveable { mutableStateOf("") }
    var stopRequest by remember { mutableStateOf<WorkoutStopRequest?>(null) }
    var replacingId by rememberSaveable { mutableStateOf<String?>(null) }
    var changes by remember { mutableStateOf(emptyList<RoutineChange>()) }
    var prBanner by remember { mutableStateOf<PersonalRecordNotice?>(null) }
    var prSource by remember { mutableStateOf<WorkoutSet?>(null) }
    var prVisible by remember { mutableStateOf(false) }
    var prRevision by remember { mutableIntStateOf(0) }
    var choosePlace by remember { mutableStateOf(false) }
    val selected = workouts.find { it.id == workoutId }
    val routine = routines.find { it.id == routineMenuId }
    val sessionItems = remember(items, workoutId) { items.filter { it.workoutId == workoutId } }
    val sessionSets = remember(sessionItems, rows) {
        val ids = sessionItems.map { it.id }.toSet()
        rows.filter { it.instanceId in ids }
    }
    val item = sessionItems.find { it.id == itemId }
    val pendingSetChange = remember(workoutId) { mutableStateOf<PendingSetChange?>(null) }
    val pending = pendingSetChange.value
    val liveRecords = remember(db) { LiveRecords(db) }
    val recordResources = currentGymResources()
    LaunchedEffect(selected?.status, sessionSets, pending) {
        val source = prSource?.takeIf { prVisible } ?: return@LaunchedEffect
        if (selected?.status != "ACTIVE") {
            prVisible = false
            return@LaunchedEffect
        }
        if (pending != null && source.id in pending.setIds) {
            if (!pending.done) prVisible = false
            return@LaunchedEffect
        }
        val updated = sessionSets.firstOrNull { it.id == source.id }
        if (updated?.matchesProvisionalRecord(source) == true) return@LaunchedEffect
        val movement = sessionItems.firstOrNull { it.id == source.instanceId }
        val replacement = if (updated?.done == true && movement != null)
            liveRecords.afterCompletion(movement, setOf(updated.id)) else null
        if (prSource != source || !prVisible) return@LaunchedEffect
        if (replacement != null && movement != null) {
            val name = exerciseName(movement.nameKo, movement.nameEn, options["language"])
            prBanner = replacement.record.notice(name, recordResources)
            prSource = replacement.source
        } else prVisible = false
    }
    LaunchedEffect(pendingSetChange, selected, sessionSets) {
        val observed = selected ?: return@LaunchedEffect
        snapshotFlow { pendingSetChange.value }.collect { request ->
            val saved = request?.committed ?: return@collect
            val rowsObserved = request.setIds.all { id -> sessionSets.firstOrNull { it.id == id }?.done == request.done }
            val alreadyExpired = observed.timerSetId == saved.timerSetId && observed.timerEndsAt == null &&
                saved.timerMonotonicMs?.let { it <= SystemClock.elapsedRealtime() } == true
            if (rowsObserved && (observed.hasSameRest(saved) || observed.updatedAt > saved.updatedAt || alreadyExpired)) {
                request.trace?.mark("room_flow_observed")
                if (pendingSetChange.value === request) {
                    pendingSetChange.value = null
                    request.trace?.mark("pending_cleared")
                }
            }
        }
    }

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
    suspend fun prepareWorkout(source: Workout?): String =
        repo.createDraft(source?.title ?: defaultTitle(), source?.id)

    fun prepareWorkoutScreen(source: Workout? = null) {
        if (starting) return
        if (active != null) {
            if (source != null && active.routineId == source.id) openWorkout(active)
            else stopRequest = WorkoutStopRequest(active.id, replace = true, sourceId = source?.id)
            return
        }
        starting = true
        write {
            try {
                workoutId = prepareWorkout(source)
                itemId = null
                page = "overview"
            } finally { starting = false }
        }
    }
    fun startWorkout(row: Workout) {
        if (starting) return
        starting = true
        write {
            try {
                val first = db.withTransaction {
                    // A previously saved route can still refer to the template.
                    val sessionId = if (row.status == "ROUTINE") prepareWorkout(row) else row.id
                    repo.start(sessionId)
                    requireNotNull(repo.dao.items(sessionId).firstOrNull())
                }
                workoutId = first.workoutId
                itemId = first.id
                confirm = ""
                page = "sets"
            } finally { starting = false }
        }
    }
    fun selectItem(row: WorkoutExercise) {
        itemId = row.id
        page = "sets"
        write { edits.changeWorkout(row.workoutId) { it.copy(activeInstanceId = row.id) } }
    }
    var restDialogOwnsPrOverlay by remember { mutableStateOf(false) }
    val prProgress = remember(prRevision) { mutableFloatStateOf(1f) }
    LaunchedEffect(prRevision, prVisible) {
        if (prVisible) {
            val start = withFrameNanos { it }
            while (prProgress.floatValue > 0f) {
                withFrameNanos { frame ->
                    prProgress.floatValue = (1f - (frame - start) / 5_000_000_000f).coerceAtLeast(0f)
                }
            }
            prVisible = false
        }
    }
    val prOverlay: @Composable (Modifier) -> Unit = { modifier ->
        AnimatedVisibility(prVisible && (page == "sets" || page == "overview"),
            modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            enter = slideInVertically(tween(200)) { -it / 2 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(160)),
        ) {
            prBanner?.let { notice -> PersonalRecordCard(notice, prProgress, prRevision) { prVisible = false } }
        }
    }
    Box(Modifier.fillMaxSize()) {
        ScreenMotion(page, Modifier.fillMaxSize(),
            direction = { old, new -> if (new == "home" || (new == "overview" && old != "home")) -1 else 1 },
        ) { screen ->
            when (screen) {
                "home" -> HomeScreen(db, routines, history, items, rows, active,
                    { prepareWorkoutScreen(it) }, { prepareWorkoutScreen() }, { homeMenu = true }, { routineMenuId = it.id },
                    openCatalog = { page = "catalog" },
                    saveSort = { sort -> write { repo.dao.save(Setting("homeRoutineSort", sort.key)) } },
                    saveCustomOrder = { ids -> write {
                        db.withTransaction {
                            repo.dao.save(Setting("homeRoutineOrder", ids.joinToString(",")))
                            repo.dao.save(Setting("homeRoutineSort", HomeRoutineSort.Custom.key))
                        }
                    } }
                )
                "catalog" -> ExercisePicker(db, ::back, onAdd = null)
                "pick-routine" -> ExercisePicker(db, ::back, onAdd = { ids ->
                    write {
                        workoutId = repo.createRoutine(defaultTitle(), ids)
                        page = "overview"
                    }
                })
                "pick-overview" -> {
                    val freeWorkout = selected != null && selected.routineId == null && selected.status != "ROUTINE"
                    ExercisePicker(db, ::back, allowCardioSelection = freeWorkout, onAdd = { ids ->
                        workoutId?.let { id -> write { repo.addExercises(id, ids, allowCardio = freeWorkout); page = returnPage } }
                    })
                }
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
                    OverviewScreen(row, sessionItems, sessionSets, pending, ::back, { exercise ->
                        if (isRoutine || row.status == "DRAFT") confirm = "start"
                        else selectItem(exercise)
                    },
                        add = { returnPage = page; page = "pick-overview" },
                        primary = {
                            when (row.status) {
                                "ROUTINE", "DRAFT" -> confirm = "start"
                                else -> { makeRoutine = false; confirm = "finish" }
                            }
                        },
                        stop = { stopRequest = WorkoutStopRequest(row.id) },
                        rename = { title -> write { edits.changeWorkout(row.id) { it.copy(title = title) } } },
                        routine = isRoutine,
                        db = db,
                        chooseReplacement = { exercise, id -> write { edits.replace(exercise, id) } },
                        editSets = ::selectItem,
                        place = gyms.find { it.id == row.gymId }?.name ?: gymString(R.string.no_location),
                        choosePlace = { choosePlace = true }.takeIf { row.status == "DRAFT" && gyms.isNotEmpty() },
                        move = { exercise, offset, finished -> write {
                            var saved = false
                            try { edits.move(exercise, offset); saved = true }
                            finally { finished(saved) }
                        } },
                        link = { exercise -> write { edits.link(exercise) } },
                        remove = { exercise -> write { edits.remove(exercise) } },
                        replace = { exercise ->
                            replacingId = exercise.id
                            returnPage = "overview"
                            page = "replace-exercise"
                        },
                        pause = { write { if (row.status == "PAUSED") repo.resume(row.id) else repo.pause(row.id) } })
                }
                "sets" -> if (selected != null && item != null) {
                    val current = item
                    var showExerciseStats by rememberSaveable(current.id) { mutableStateOf(false) }
                    Box(Modifier.fillMaxSize()) {
                        WorkoutEntry(
                            selected, current, sessionItems, sessionSets, repo, edits, ::back,
                            selectItem = { id -> sessionItems.find { it.id == id }?.let(::selectItem) },
                            notifyPr = { notice, source ->
                                prBanner = notice
                                prSource = source
                                prRevision++
                                prVisible = true
                            },
                            prOverlay = prOverlay,
                            onRestDialogVisible = { restDialogOwnsPrOverlay = it },
                            replace = { replacingId = current.id; returnPage = "sets"; page = "replace-exercise" },
                            persist = write,
                            pendingSetChange = pendingSetChange,
                            openStats = { showExerciseStats = true }
                        )
                        if (showExerciseStats) {
                            val closeStats = { showExerciseStats = false }
                            BackHandler(onBack = closeStats)
                            Surface(Modifier.fillMaxSize()) {
                                ExerciseStatsPage(db, closeStats, onEnterWeight, initialExerciseId = current.exerciseId)
                            }
                        }
                    }
                }
                "result" -> workoutId?.let { WorkoutResultScreen(db, it, ::back, onEnterWeight) }
            }
        }
        if (!restDialogOwnsPrOverlay) prOverlay(Modifier.align(Alignment.TopCenter).zIndex(1f))
    }
    LaunchedEffect(page) {
        if (page != "sets" && page != "overview") prVisible = false
    }

    if (homeMenu) AddRoutineSheet(
        close = { homeMenu = false },
        create = { homeMenu = false; page = "pick-routine" },
        fromHistory = { homeMenu = false; page = "from-history" },
    )
    if (routine != null && editRoutine.isBlank()) RoutineActions(
        routine.title, { routineMenuId = null }, { editRoutine = "name" }, { editRoutine = "memo" },
        { write { repo.copyRoutine(routine.id, "${routine.title} 복사"); routineMenuId = null } },
        { editRoutine = "delete" },
    )
    if (routine != null) when (editRoutine) {
        "name" -> RoutineNameDialog(routine.title, { editRoutine = "" }) { title ->
            write { edits.changeWorkout(routine.id) { it.copy(title = title) }; editRoutine = ""; routineMenuId = null }
        }
        "memo" -> EditText(gymString(R.string.routine_note), routine.memo, { editRoutine = "" }, allowBlank = true) { memo ->
            write { edits.changeWorkout(routine.id) { it.copy(memo = memo) }; editRoutine = ""; routineMenuId = null }
        }
        "delete" -> Confirm(gymString(R.string.delete_routine), gymString(R.string.delete_routine_prompt), { editRoutine = "" }, {
            write { repo.setDeleted(routine.id, true); editRoutine = ""; routineMenuId = null }
        }, gymString(R.string.delete))
    }
    when (confirm) {
        "start" -> selected?.let { row ->
            val close = { confirm = "" }
            FreeWorkoutStartDialog(close) { startWorkout(row) }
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
        val unavailable = gymString(R.string.no_routines)
        WorkoutStopDialog(close = { stopRequest = null }) {
            stopRequest = null
            val source = workouts.find { it.id == request.sourceId && it.status == "ROUTINE" && it.deletedAt == null }
            if (request.sourceId != null && source == null) write { error(unavailable) }
            else write {
                val draft = db.withTransaction {
                    repo.discard(request.workoutId)
                    if (request.replace) prepareWorkout(source) else null
                }
                if (draft == null) page = "home"
                else {
                    workoutId = draft
                    itemId = null
                    page = "overview"
                }
            }
        }
    }
    if (choosePlace) {
        val places = listOf(null to gymString(R.string.no_location)) + gyms.map { it.id to it.name }
        DetailChoices(gymString(R.string.workout_location), places.map { it.second },
            places.indexOfFirst { it.first == selected?.gymId }, { choosePlace = false }) { index ->
            workoutId?.let { workout -> write {
                edits.changeWorkout(workout) { it.copy(gymId = places[index].first) }
                choosePlace = false
            } }
        }
    }
    if (changes.isNotEmpty() && selected != null) RoutineChangesSheet(
        changes, close = { changes = emptyList() },
        update = { write { repo.updateRoutineFromWorkout(selected.id); changes = emptyList() } },
        saveNew = { write { repo.copyRoutine(selected.id, selected.title); changes = emptyList() } },
    )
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen(
    db: GymDatabase, routines: List<Workout>, history: List<Workout>, exercises: List<WorkoutExercise>, sets: List<WorkoutSet>,
    active: Workout?, open: (Workout) -> Unit, start: () -> Unit, add: () -> Unit, more: (Workout) -> Unit,
    openCatalog: () -> Unit, saveSort: (HomeRoutineSort) -> Unit, saveCustomOrder: (List<String>) -> Unit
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
    val energy = rememberWorkoutEnergyEstimator(db)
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
                val label = gymString(R.string.exercise_search)
                Box(Modifier.size(48.dp).combinedClickable(
                    role = Role.Button,
                    onClick = openCatalog,
                    onLongClickLabel = gymString(R.string.routine_list_menu),
                    onLongClick = { if (widgets.isEmpty()) editOrder = true else showListMenu = true },
                ), contentAlignment = Alignment.Center) {
                    HomeLayoutIcon(false, GymHomeSecondary, Modifier.size(25.dp)
                        .semantics { contentDescription = label })
                }
                DropdownMenu(expanded = showListMenu, onDismissRequest = { showListMenu = false },
                    containerColor = popupBackground(Color(0xFF202020))) {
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
            modifier = Modifier.weight(1f).fillMaxWidth().fadeOnChange(grid, GymMotion.expand),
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
                val minutes = records.mapNotNull { it.elapsedMs.takeIf { ms -> ms > 0 } }
                    .takeIf { it.isNotEmpty() }?.average()?.div(60_000)?.roundToInt()?.coerceAtLeast(1)
                val kcal = records.mapNotNull(energy::estimate).takeIf { it.isNotEmpty() }?.average()
                Box(Modifier.animateItem(placementSpec = tween(GymMotion.expand))) {
                    RoutineTile(row.title, primaryMuscles, subtitle, grid, showSummary,
                        routineExercises[row.id].orEmpty().size, records.size, minutes, kcal,
                        { open(row) }, { more(row) })
                }
            }
            if (showWidgets) for (widget in widgets) when (widget) {
                "goals" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { GoalSummary(db, compact = true) }
                "pr" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { HomeRecords(db, LocalDate.now(), options) }
                "body" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { HomeBody(db, LocalDate.now(), options["unit"] ?: "kg") }
                "recovery" -> item(key = widget, span = { GridItemSpan(maxLineSpan) }) { HomeRecovery(history, exercises, sets, options) }
            }
        }
        if (active == null || active.status == "DRAFT") HomeWorkoutActions(start, add)
    }
}

@Composable
private fun HomeWorkoutActions(start: () -> Unit, add: () -> Unit) {
    val type = MaterialTheme.typography
    Row(
        Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, top = 4.dp, bottom = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val shape = RoundedCornerShape(GymHomeActionCorner)
        val button = Modifier.weight(1f).heightIn(min = GymHomeActionHeight)
        val labelStyle = type.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        val startPress = remember { MutableInteractionSource() }
        val addPress = remember { MutableInteractionSource() }
        Button(
            onClick = start, modifier = button.pressScale(startPress), shape = shape,
            interactionSource = startPress,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GymHomeAccent, contentColor = Color.Black)
        ) {
            HomeLogo(Color.Black, Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(gymString(R.string.home_free_workout), style = labelStyle)
        }
        Button(
            onClick = add, modifier = button.pressScale(addPress), shape = shape,
            interactionSource = addPress,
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

@Composable
private fun RoutineTile(
    title: String, muscles: List<String>, subtitle: String, grid: Boolean, summary: Boolean,
    exerciseCount: Int, completed: Int, minutes: Int?, kcal: Double?, open: () -> Unit, more: () -> Unit
) {
    val type = MaterialTheme.typography
    val menuLabel = gymString(R.string.routine_more, title)
    Surface(onClick = open, color = Color(0xFF171717), shape = RoundedCornerShape(18.dp)) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = if (grid && summary) 174.dp else if (summary || grid) 107.dp else 76.dp)
                .padding(start = if (grid) 12.dp else 18.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (grid) {
                Text(title, style = type.titleLarge, color = Color.White, fontWeight = FontWeight.ExtraBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (summary) {
                    if (muscles.isNotEmpty()) Text(displayMuscles(muscles.joinToString(", ")), color = Color(0xFF32C979),
                        style = type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    RoutineMetric("dumbbell", gymString(R.string.routine_exercise_count, exerciseCount))
                    RoutineMetric("clock", minutes?.let { gymString(R.string.routine_duration_estimate, it) } ?: "—")
                    RoutineMetric("flame", workoutEnergyLabel(kcal))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(gymString(R.string.routine_frequency_count, completed), color = GymHomeSecondary, style = type.bodyMedium)
                    RoutineMenu(menuLabel, more)
                }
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
private fun RoutineMetric(icon: String, label: String) {
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        WorkoutActionIcon(icon, GymHomeSecondary, Modifier.size(15.dp))
        Text(label, color = GymHomeSecondary, style = MaterialTheme.typography.bodyMedium)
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
            HomeLogo(if (workout.status == "ACTIVE") GymHomeAccent else GymHomeSecondary, Modifier.size(d.homeWorkoutLogo)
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
    Image(painterResource(R.drawable.ic_gymnote_mark), null,
        modifier.graphicsLayer { scaleX = .8f; scaleY = .8f },
        colorFilter = ColorFilter.tint(color))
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
    row: Workout, items: List<WorkoutExercise>, sets: List<WorkoutSet>, pending: PendingSetChange?, back: () -> Unit,
    open: (WorkoutExercise) -> Unit, add: () -> Unit, primary: () -> Unit, stop: () -> Unit,
    db: GymDatabase, chooseReplacement: (WorkoutExercise, String) -> Unit,
    rename: (String) -> Unit, routine: Boolean, editSets: (WorkoutExercise) -> Unit, pause: () -> Unit,
    place: String, choosePlace: (() -> Unit)?,
    move: (WorkoutExercise, Int, (Boolean) -> Unit) -> Unit, link: (WorkoutExercise) -> Unit,
    remove: (WorkoutExercise) -> Unit, replace: (WorkoutExercise) -> Unit
) {
    var more by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var ordering by rememberSaveable(row.id) { mutableStateOf(false) }
    var itemOptions by remember { mutableStateOf<WorkoutExercise?>(null) }
    var visualItem by remember { mutableStateOf<WorkoutExercise?>(null) }
    val visuals = rememberExerciseVisuals()
    val preparation = routine || row.status == "DRAFT"
    var suggestedReplacement by remember { mutableStateOf<WorkoutExercise?>(null) }
    var confirmItem by remember { mutableStateOf<Pair<WorkoutExercise, Boolean>?>(null) }
    var revealed by rememberSaveable(row.id) { mutableStateOf<String?>(null) }
    val editable = row.status != "PAUSED"
    val listState = rememberLazyListState()
    val savedOrder = remember(items) { items.map { it.id } }
    val itemsById = remember(items) { items.associateBy { it.id } }
    var order by remember(row.id, savedOrder) { mutableStateOf(savedOrder) }
    var draggedId by remember(row.id, savedOrder) { mutableStateOf<String?>(null) }
    var dragCenter by remember { mutableFloatStateOf(0f) }
    val edge = with(LocalDensity.current) { 48.dp.toPx() }

    fun toggleOrdering() {
        revealed = null
        ordering = !ordering
    }
    fun reorderAtCenter() {
        val id = draggedId ?: return
        val current = order.indexOf(id)
        val visible = listState.layoutInfo.visibleItemsInfo
        val moving = visible.firstOrNull { it.key == id } ?: return
        val center = moving.offset + moving.size / 2f
        val target = if (dragCenter > center) {
            visible.lastOrNull { it.key != id && it.offset + it.size / 2f < dragCenter && it.index > moving.index }
        } else {
            visible.firstOrNull { it.key != id && it.offset + it.size / 2f > dragCenter && it.index < moving.index }
        }
        val targetId = target?.key as? String ?: return
        val destination = order.indexOf(targetId)
        if (current >= 0 && destination >= 0 && current != destination &&
            (destination > current) == (dragCenter > center)) {
            order = order.toMutableList().apply { add(destination, removeAt(current)) }
        }
    }
    LaunchedEffect(draggedId, savedOrder) {
        if (draggedId == null) return@LaunchedEffect
        while (draggedId != null) {
            withFrameMillis { }
            val layout = listState.layoutInfo
            val top = layout.viewportStartOffset + edge
            val bottom = layout.viewportEndOffset - edge
            val speed = when {
                dragCenter < top -> ((dragCenter - top) * .16f).coerceAtLeast(-edge * .3f)
                dragCenter > bottom -> ((dragCenter - bottom) * .16f).coerceAtMost(edge * .3f)
                else -> 0f
            }
            if (speed != 0f && listState.scrollBy(speed) != 0f) reorderAtCenter()
        }
    }
    BackHandler(revealed != null || ordering) {
        if (ordering) toggleOrdering() else revealed = null
    }
    val setsByExercise = remember(sets) { sets.groupBy { it.instanceId } }
    val d = WorkoutDesign
    Column(Modifier.fillMaxSize().background(d.background)) {
        FreeWorkoutHeader(row.title, back, closeOrdering = if (ordering) ::toggleOrdering else null) { more = true }
        LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(d.rowSpacing)) {
            item {
                val loads = remember(items, setsByExercise) { workoutMuscleLoads(items, setsByExercise) }
                WorkoutAnatomy(loads)
                if (row.memo.isNotBlank()) Text(row.memo, Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = d.muted)
                if (choosePlace != null) TextButton(onClick = choosePlace, modifier = Modifier.padding(start = 8.dp)) {
                    Text(place, color = d.accent)
                } else if (row.gymId != null) Text(place, Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = d.muted)
            }
            items(order.mapNotNull(itemsById::get), key = { it.id }) { item ->
                val itemSets = setsByExercise[item.id].orEmpty()
                val count = if (preparation) itemSets.size else completedOverviewSets(itemSets, pending)
                val setAccent = when (count) {
                    in 1..2 -> d.setCountLow
                    in 3..4 -> d.setCountMedium
                    0 -> if (preparation) d.muted else Color(0xFF444444)
                    else -> d.accent
                }
                val openReplacement = {
                    revealed = null
                    if (preparation) suggestedReplacement = item
                    else if (itemSets.any { it.done }) confirmItem = item to true else replace(item)
                }
                val removeItem = {
                    revealed = null
                    if (preparation) remove(item) else confirmItem = item to false
                }
                OverviewExerciseSwipe(
                    open = revealed == item.id,
                    enabled = editable && !ordering,
                    onReveal = { show -> revealed = if (show) item.id else null },
                    onReplace = openReplacement, onRemove = removeItem,
                    modifier = Modifier.animateItem(fadeInSpec = tween(GymMotion.sets),
                        fadeOutSpec = tween(GymMotion.sets),
                        placementSpec = if (draggedId == item.id) null else tween(GymMotion.sets))
                        .zIndex(if (draggedId == item.id) 1f else 0f)
                        .graphicsLayer {
                            if (draggedId == item.id) {
                                val cell = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == item.id }
                                if (cell != null) translationY = dragCenter - cell.offset - cell.size / 2f
                            }
                        },
                ) {
                    val card = RoundedCornerShape(d.rowCorner)
                    val container = Modifier.padding(horizontal = d.cardInset)
                        .clip(card).background(d.cardBackground).border(d.cardBorderWidth, d.cardBorder, card)
                    Row(Modifier.fillMaxWidth().then(container).clickable(enabled = !ordering) {
                        if (revealed != null) revealed = null else open(item)
                    }.padding(horizontal = d.cardContentInset, vertical = d.cardVerticalPadding)
                        .heightIn(min = d.rowHeight),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(d.countWidth), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (preparation || count > 0) {
                                Text(count.toString(), color = setAccent, fontWeight = d.countWeight,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = d.countSize, lineHeight = d.countSize * 1.1f))
                                Text(gymString(R.string.set), color = d.muted,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = d.countLabelSize))
                            }
                        }
                        if (item.groupId != null) Box(
                            Modifier.padding(end = 5.dp).width(3.dp).height(40.dp).background(MaterialTheme.colorScheme.primary)
                        )
                        ExerciseThumbnail(visuals[item.exerciseId], d.thumbnail)
                        Box(Modifier.padding(start = d.dividerGap).width(d.dividerWidth)
                            .height(d.dividerHeight).background(setAccent))
                        Column(Modifier.weight(1f).padding(start = d.textGap)) {
                            val type = MaterialTheme.typography
                            Text(item.displayName(), color = d.text, fontWeight = d.exerciseWeight,
                                style = type.titleMedium.copy(fontSize = d.exerciseSize, lineHeight = d.exerciseSize * 1.25f))
                            val target = (muscles(item.primaryMuscle) + muscles(item.secondaryMuscle)).distinct()
                            if (target.isNotEmpty()) Text(displayMuscles(target.joinToString(", ")),
                                Modifier.padding(top = d.muscleLabelGap), color = d.muted,
                                style = type.bodySmall.copy(fontSize = d.muscleSize))
                        }
                        if (ordering) {
                            val label = gymString(R.string.reorder_done)
                            val toggle by rememberUpdatedState(::toggleOrdering)
                            val dragEnabled by rememberUpdatedState(order == savedOrder && draggedId == null)
                            val onDragFinished by rememberUpdatedState {
                                if (draggedId == item.id) {
                                    draggedId = null
                                    val step = order.indexOf(item.id) - savedOrder.indexOf(item.id)
                                    if (step != 0) move(item, step) { saved ->
                                        if (!saved) order = savedOrder
                                    }
                                }
                            }
                            Box(Modifier.size(d.touchSize)
                                .semantics { contentDescription = label }
                                .pointerInput(item.id) { detectTapGestures(onLongPress = { toggle() }) }
                                .pointerInput(item.id, savedOrder) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            if (dragEnabled) listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == item.id }?.let { cell ->
                                                    dragCenter = cell.offset + cell.size / 2f
                                                    draggedId = item.id
                                                }
                                        },
                                        onDragCancel = {
                                            if (draggedId == item.id) { draggedId = null; order = savedOrder }
                                        },
                                        onDragEnd = { onDragFinished() },
                                    ) { change, delta ->
                                        if (draggedId == item.id) {
                                            change.consume()
                                            dragCenter += delta
                                            reorderAtCenter()
                                        }
                                    }
                                }, contentAlignment = Alignment.Center) {
                                EntryMark("reorder", d.muted, Modifier.size(d.iconSize))
                            }
                        } else if (editable) {
                            FreeWorkoutMore(onLongClick = ::toggleOrdering) { itemOptions = item }
                        }
                    }
                }
            }
        }
        FreeWorkoutActions(items.isNotEmpty(), row.status in listOf("ACTIVE", "PAUSED"),
            add = add, primary = primary)
    }
    if (more) TrainingActionSheet(row.title, { more = false }) {
        TrainingActionRow(gymString(R.string.rename), { more = false; naming = true }) {
            EntryMark("pencil", Color.White, Modifier.size(21.dp))
        }
        if (editable) TrainingActionRow(if (ordering) gymString(R.string.reorder_done) else gymString(R.string.reorder), {
            toggleOrdering()
            more = false
        }) { EntryMark("reorder", Color.White, Modifier.size(21.dp)) }
        if (row.status in listOf("ACTIVE", "PAUSED")) TrainingActionRow(
            gymString(if (row.status == "PAUSED") R.string.workout_resume_action else R.string.workout_pause_action),
            { more = false; pause() }
        ) { EntryMark(if (row.status == "PAUSED") "play" else "pause", Color.White, Modifier.size(21.dp)) }
        if (!routine) TrainingActionRow(gymString(R.string.stop_workout), { more = false; stop() }) {
            EntryMark("stop", Color.White, Modifier.size(21.dp))
        }
    }
    if (naming) {
        if (routine) RoutineNameDialog(row.title, { naming = false }) { title -> rename(title); naming = false }
        else EditText(gymString(R.string.rename), row.title, { naming = false }) { title -> rename(title); naming = false }
    }
    itemOptions?.let { item ->
        TrainingActionSheet(item.displayName(), { itemOptions = null }) {
            TrainingActionRow(gymString(R.string.edit_set), { itemOptions = null; editSets(item) }) {
                MenuIcon("list", Color.White, Modifier.size(21.dp))
            }
            TrainingActionRow(gymString(R.string.exercise_visual), { itemOptions = null; visualItem = item }) {
                EntryMark("play", Color.White, Modifier.size(21.dp))
            }
            TrainingActionRow(gymString(if (item.groupId == null) R.string.link_next_superset else R.string.unlink_superset), {
                link(item)
                itemOptions = null
            }) { EntryMark("link", Color.White, Modifier.size(21.dp)) }
            TrainingActionRow(gymString(R.string.reorder), { itemOptions = null; toggleOrdering() }) {
                EntryMark("reorder", Color.White, Modifier.size(21.dp))
            }
            TrainingActionRow(gymString(R.string.replace_exercise), {
                itemOptions = null
                if (preparation) suggestedReplacement = item
                else if (sets.any { it.instanceId == item.id && it.done }) confirmItem = item to true else replace(item)
            }) { EntryMark("replace", Color.White, Modifier.size(21.dp)) }
            TrainingActionRow(gymString(R.string.remove_exercise), {
                itemOptions = null
                if (preparation) remove(item) else confirmItem = item to false
            }) { EntryMark("trash", Color.White, Modifier.size(21.dp)) }
        }
    }
    visualItem?.let { item ->
        Options(item.displayName(), { visualItem = null }) {
            ExerciseVisualPreview(visuals[item.exerciseId], item.exerciseId, item.displayName())
        }
    }
    suggestedReplacement?.let { item ->
        ExerciseReplacementDialog(db, item, visuals, close = { suggestedReplacement = null },
            more = { suggestedReplacement = null; replace(item) },
            confirm = { id -> suggestedReplacement = null; chooseReplacement(item, id) })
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

internal fun completedOverviewSets(sets: List<WorkoutSet>, pending: PendingSetChange?): Int =
    sets.count { row -> if (pending != null && row.id in pending.setIds) pending.done else row.done }

internal fun countsSet(row: WorkoutSet, options: Map<String, String>): Boolean =
    row.done && (row.type != "웜업" || options["includeWarmup"] == "true") &&
        (row.type != "드랍" || options["includeDrop"] != "false")
