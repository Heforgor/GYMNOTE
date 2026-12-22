package com.gymnote.app.training

import com.gymnote.app.ui.exerciseName
import com.gymnote.app.ui.currentGymResources
import com.gymnote.app.ui.displayName
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.scaleOut
import com.gymnote.app.ui.GymMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.metrics.DetailChoices
import com.gymnote.app.metrics.FitnessMath
import com.gymnote.app.ui.LocalOptions
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private data class SetTypeMark(val letter: String, val pending: Color, val done: Color)

private val setTypeMarks = mapOf(
    "웜업" to SetTypeMark("W", Color(0xFF99713B), Color(0xFFFFAD42)),
    "컴파운드" to SetTypeMark("C", Color(0xFF376D86), Color(0xFF48BDF5)),
    "슈퍼" to SetTypeMark("S", Color(0xFF8D7D38), Color(0xFFEACB43)),
    "트라이" to SetTypeMark("T", Color(0xFF765B9D), Color(0xFFB48AF9)),
    "드랍" to SetTypeMark("D", Color(0xFF944646), Color(0xFFFF6464)),
    "암랩" to SetTypeMark("A", Color(0xFF328779), Color(0xFF40D9BF)),
    "실패" to SetTypeMark("F", Color(0xFF985473), Color(0xFFF37BAF)),
    "보조" to SetTypeMark("H", Color(0xFF596695), Color(0xFF8B9FFF)),
)

private class PendingSetInput(val weight: Boolean, val amount: Long?) {
    val saved = CompletableDeferred<Boolean>()
    fun apply(row: WorkoutSet) = if (weight) row.copy(weightMg = amount) else row.copy(reps = amount?.toInt())
}

internal data class PendingSetChange(
    val setIds: Set<String>,
    val done: Boolean,
    val preview: Workout,
    val rest: SetRestDeadline?,
    val trace: RestTimerTrace?,
    val committed: Workout? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutEntry(
    workout: Workout, item: WorkoutExercise, allItems: List<WorkoutExercise>, allSets: List<WorkoutSet>,
    repo: GymRepository, edits: TrainingEdits, back: () -> Unit,
    selectItem: (String) -> Unit, notifyPr: (PersonalRecordNotice, WorkoutSet) -> Unit, replace: () -> Unit,
    prOverlay: @Composable (Modifier) -> Unit, onRestDialogVisible: (Boolean) -> Unit,
    persist: (suspend () -> Unit) -> Unit,
    pendingSetChange: MutableState<PendingSetChange?>,
    openStats: () -> Unit = {},
) {
    val options = LocalOptions.current
    val write = rememberWrite()
    val sets = remember(allSets, item.id) { allSets.filter { it.instanceId == item.id } }
    val listState = rememberLazyListState()
    val current = item.id
    var fieldId by rememberSaveable(current) { mutableStateOf<String?>(null) }
    var fieldWeight by rememberSaveable(current) { mutableStateOf(true) }
    var input by rememberSaveable(current) { mutableStateOf("") }
    var selectAll by rememberSaveable(current) { mutableStateOf(false) }
    var unit by rememberSaveable(current) { mutableStateOf(options["unit"] ?: "kg") }
    var expandedTimer by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var confirmReplacement by remember(current) { mutableStateOf(false) }
    var demoOpen by rememberSaveable(current) { mutableStateOf(false) }
    var setMenu by remember { mutableStateOf<WorkoutSet?>(null) }
    var replaceSets by remember(current) { mutableStateOf<RecentSetGroup?>(null) }
    var replacingSets by remember(current) { mutableStateOf(false) }
    var pickRecent by remember(current) { mutableStateOf(false) }
    var detailSet by remember { mutableStateOf<Pair<String, String>?>(null) }
    var noteOpen by rememberSaveable(current) { mutableStateOf(false) }
    var pinnedVisible by rememberSaveable(current) { mutableStateOf(false) }
    var details by rememberSaveable(current) { mutableStateOf(false) }
    var tips by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val smart = remember(repo.db) { SmartTraining(repo.db) }
    val records = remember(repo.db) { LiveRecords(repo.db) }
    val recordResources = currentGymResources()
    val invalidNumberLabel = gymString(R.string.entry_number_required)
    val gyms by remember(repo.db) { repo.dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    var otherPlace by rememberSaveable(current) { mutableStateOf(false) }
    var configureTarget by rememberSaveable(current) { mutableStateOf(false) }
    var configureSetId by rememberSaveable(current) { mutableStateOf<String?>(null) }
    var showPlates by rememberSaveable(current) { mutableStateOf(false) }
    var bulkDialog by remember { mutableStateOf<Pair<WorkoutSet, Boolean>?>(null) }
    var inputScope by rememberSaveable(current) { mutableStateOf("one") }
    var undoInput by remember { mutableStateOf<List<WorkoutSet>?>(null) }
    val notes by remember(repo.db) { repo.dao.notes() }.collectAsStateWithLifecycle(emptyList())
    val exerciseNotes = notes.filter { it.exerciseId == item.exerciseId && it.deletedAt == null }
    val context = LocalContext.current
    val boot = remember(context) { deviceBootCount(context) }
    var error by remember { mutableStateOf("") }
    var directInput by rememberSaveable(current) { mutableStateOf(false) }
    var holdClock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastRestTrace by remember(workout.id) { mutableStateOf<RestTimerTrace?>(null) }
    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    val restSeconds = options["restSeconds"]?.toIntOrNull()?.coerceIn(0, 600) ?: 60
    val exerciseRest = item.configuredRestSeconds(options[exerciseRestKey(item.exerciseId)])
    val restStep = restAdjustment(options["restLiveStep"], 5)
    val editable = workout.status != "PAUSED"
    val isLive = workout.status in listOf("ACTIVE", "PAUSED")
    val visuals = rememberExerciseVisuals()
    val demonstration = visuals[item.exerciseId]
    val showDemo = options["showWorkoutDemo"] != "false"
    var recent by remember(item.exerciseId, item.weightMode) { mutableStateOf(emptyList<RecentSetGroup>()) }
    LaunchedEffect(smart, item.exerciseId, item.weightMode) { recent = smart.recentSetGroups(item, includeIncomplete = true) }
    val planValue by remember(repo.db, item.id) { repo.dao.settingValue(planKey(item)) }
        .collectAsStateWithLifecycle(null)
    val routineTarget = workout.routineId != null || workout.status == "ROUTINE"
    val target = remember(options, item.exerciseId, planValue, routineTarget) {
        storedProgressionPlan(planValue, item.exerciseId) ?: progressionDefault(options, item.exerciseId).let { defaults ->
            if (routineTarget) defaults.copy(count = null) else defaults
        }
    }
    val recommendationsEnabled = isLive && target.enabled && options["enableOverload"] != "false" &&
        item.weightMode == "external" && !item.isTimedHold &&
        (target.reps != null || target.overrides.isNotEmpty() || routineTarget && sets.any { it.plannedReps != null })
    var progressionHistory by remember(item.id, workout.gymId) { mutableStateOf(emptyList<ProgressionSession>()) }
    LaunchedEffect(smart, workout.id, workout.gymId, item, allItems, recommendationsEnabled) {
        progressionHistory = if (recommendationsEnabled) smart.progressionHistory(workout, item) else emptyList()
    }
    val gym = gyms.find { it.id == workout.gymId }
    val suggestion = remember(recommendationsEnabled, target, sets, progressionHistory, routineTarget, item.equipment, gym) {
        if (!recommendationsEnabled) null else progressionSuggestion(
            ProgressionSession(sets, target, routineTarget), progressionHistory,
        ) { progressionCanLoad(item, gym, it) }
    }
    val field = sets.find { it.id == fieldId }
    LaunchedEffect(current) { listState.scrollToItem(0) }
    val keypadField = field?.let { KeypadField(it.id, fieldWeight) }
    val keypadViewport = rememberKeypadViewport(listState, keypadField, sets.indexOf(field) + 1)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var workoutClock by remember(workout.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle, workout.id, workout.status) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                workoutClock = System.currentTimeMillis()
                if (workout.status != "ACTIVE") break
                delay(1_000L.milliseconds)
            } while (true)
        }
    }
    val entryPresent = remember(current) { mutableStateOf(true) }
    DisposableEffect(entryPresent) { onDispose { entryPresent.value = false } }
    val pendingInputs = remember(current) { mutableMapOf<Pair<String, Boolean>, PendingSetInput>() }
    val inputsById = remember(sets) { sets.associateBy { it.id } }
    val observedInputs by rememberUpdatedState(inputsById)
    LaunchedEffect(sets) {
        val observed = observedInputs
        pendingInputs.entries.removeAll { (key, input) ->
            input.saved.isCompleted && observed[key.first]?.let { input.apply(it) == it } == true
        }
    }
    var pendingChange by pendingSetChange
    val displayedChange = pendingChange?.takeIf { workout.status == "ACTIVE" }
    val timerWorkout = displayedChange?.let { it.committed ?: it.preview } ?: workout
    val wallDeadline = timerWorkout.timerEndsAt
    val monotonicDeadline = timerWorkout.timerMonotonicMs
        ?.takeIf { displayedChange != null || (boot != null && timerWorkout.bootCount == boot) }
    fun remainingRest(sample: RestClockSample): Long? =
        monotonicDeadline?.minus(sample.monotonicMs)
            ?: wallDeadline?.minus(sample.wallMs) ?: timerWorkout.timerRemainingMs

    val restClock = remember(wallDeadline, monotonicDeadline) { mutableStateOf(RestClockSample.now()) }
    val timerTrace = displayedChange?.trace ?: lastRestTrace?.takeIf {
        it.matches(wallDeadline, timerWorkout.timerMonotonicMs)
    }
    val latestTimerTrace by rememberUpdatedState(timerTrace)
    LaunchedEffect(lifecycle, wallDeadline, monotonicDeadline) {
        if (wallDeadline == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previousSecond: Int? = null
            while (true) {
                val sample = RestClockSample.now()
                val remaining = remainingRest(sample) ?: break
                restClock.value = sample
                val seconds = restDisplaySeconds(remaining, running = remaining > 0L)
                latestTimerTrace?.mark("countdown_first_sample", sample.monotonicMs)
                if (previousSecond != null && previousSecond != seconds) {
                    latestTimerTrace?.mark("countdown_first_change", sample.monotonicMs)
                }
                previousSecond = seconds
                if (remaining <= 0L) break
                delay(((remaining % 1_000L).takeIf { it > 0L } ?: 1_000L).milliseconds)
            }
        }
    }
    val holdRunning = item.isTimedHold && workout.status == "ACTIVE" && sets.any { !it.done && it.startedAt != null }
    LaunchedEffect(lifecycle, holdRunning) {
        if (!holdRunning) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                holdClock = System.currentTimeMillis()
                delay(1_000L.milliseconds)
            }
        }
    }
    val view = LocalView.current
    DisposableEffect(view, workout.status, options["keepScreen"]) {
        val original = view.keepScreenOn
        view.keepScreenOn = workout.status == "ACTIVE" && options["keepScreen"] != "false"
        onDispose { view.keepScreenOn = original }
    }

    fun validFinalInput(value: String): Boolean =
        validSetNumber(value, fieldWeight, final = true) && (field?.done != true ||
            if (fieldWeight) value.isNotBlank() || item.weightMode == "bodyweight" else (value.toIntOrNull() ?: 0) > 0)

    fun focus(row: WorkoutSet, weight: Boolean, changeScope: String = "one") {
        fieldId = row.id
        fieldWeight = weight
        input = if (weight) displayWeight(row.weightMg, unit) else row.reps?.toString().orEmpty()
        selectAll = true
        inputScope = changeScope
        undoInput = sets.takeIf { changeScope != "one" }
    }
    fun update(value: String) {
        val id = fieldId ?: return
        val weight = fieldWeight
        val changeScope = inputScope
        if (!validSetNumber(value, weight)) return
        input = value
        selectAll = false
        val amount = if (weight) weightMg(value, unit) else value.toLongOrNull()
        if (amount == null && value.isNotBlank()) return
        val row = sets.firstOrNull { it.id == id } ?: return
        val affected = when (changeScope) {
            "all" -> sets.filterNot { it.done }
            "next" -> sets.filter { !it.done && it.position >= row.position }
            else -> listOf(row).filterNot {
                it.done && (if (weight) value.isBlank() && item.weightMode != "bodyweight" else (amount ?: 0) <= 0)
            }
        }
        val edit = PendingSetInput(weight, amount)
        val keys = affected.map { it.id to weight }
        for (key in keys) pendingInputs[key] = edit
        val inputUnit = unit
        persist {
            var saved = false
            try {
                smart.applyInput(id, inputUnit, value, weight, changeScope)
                saved = true
            } finally {
                edit.saved.complete(saved)
                for (key in keys) {
                    val observed = observedInputs[key.first]
                    if (pendingInputs[key] === edit && (!saved || observed?.let { edit.apply(it) == it } == true)) {
                        pendingInputs.remove(key)
                    }
                }
            }
        }
    }
    suspend fun undoable(before: List<WorkoutSet>, message: String) {
        val applied = smart.inputSnapshot(item.id)
        if (before != applied &&
            snackbar.showSnackbar(message, "실행 취소", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed
        ) smart.restoreInputs(item.id, before, applied)
    }
    fun closeKeyboard() {
        val snapshot = undoInput
        fieldId = null
        undoInput = null
        if (snapshot != null) write { undoable(snapshot, "미완료 세트를 변경했습니다.") }
    }
    fun moveField(step: Int) {
        val index = sets.indexOfFirst { it.id == fieldId }
        if (index < 0) return
        val offset = index * 2 + (if (fieldWeight) 0 else 1) + step
        if (offset in 0 until sets.size * 2) {
            closeKeyboard()
            focus(sets[offset / 2], offset % 2 == 0)
        }
    }
    suspend fun reportCompletion(completed: List<WorkoutSet>, moveWithinPair: Boolean = false) {
        records.afterCompletion(item, completed.mapTo(mutableSetOf()) { it.id })?.let { (record, source) ->
            val name = exerciseName(item.nameKo, item.nameEn, options["language"])
            notifyPr(record.notice(name, recordResources), source)
        }
        val target = repo.dao.workout(workout.id)?.activeInstanceId
        if (moveWithinPair && item.groupId != null && target != null && current != target &&
            repo.dao.rows(item.id).any { !it.done }) {
            closeKeyboard()
            selectItem(target)
        }
    }
    fun submitSetChange(rows: List<WorkoutSet>, done: Boolean, wholeExercise: Boolean = false, afterSave: suspend () -> Unit) {
        if (pendingChange != null || workout.status != "ACTIVE" || rows.isEmpty()) return
        val wall = System.currentTimeMillis()
        val monotonic = SystemClock.elapsedRealtime()
        val trace = if (debuggable) RestTimerTrace(monotonic).apply { mark("click", monotonic) } else null
        val ids = rows.mapTo(mutableSetOf()) { it.id }
        if (done && fieldId in ids && !validFinalInput(input)) {
            error = invalidNumberLabel
            return
        }
        val editsToSave = pendingInputs.filterKeys { it.first in ids }
        val last = rows.last()
        val rest = if (done) {
            val projected = rows.map { row ->
                val weighted = editsToSave[row.id to true]?.apply(row) ?: row
                editsToSave[row.id to false]?.apply(weighted) ?: weighted
            }
            try {
                requireSetCompletion(item, projected, wall)
            } catch (invalid: IllegalArgumentException) {
                error = invalid.message ?: invalidNumberLabel
                return
            }
            val unfinished = allSets.filter { !it.done && it.id !in ids }
            val partner = item.groupId?.let { group ->
                allItems.filter { it.groupId == group }.takeIf { it.size == 2 }?.firstOrNull { it.id != item.id }
            }
            setRestDeadline(effectiveRestSeconds(last.restSeconds, exerciseRest, restSeconds), wall, monotonic,
                hasNextSet = unfinished.isNotEmpty(),
                waitingForPartner = unfinished.any { it.instanceId == partner?.id && it.position <= last.position })
        } else null
        val preview = if (done || workout.timerSetId in ids) workout.withSetRest(last.id, rest) else workout
        trace?.deadline(preview.timerEndsAt, preview.timerMonotonicMs)
        val request = PendingSetChange(ids, done, preview, rest, trace)
        val wasExpanded = expandedTimer
        lastRestTrace = trace
        pendingChange = request
        trace?.mark("pending_set")
        if (rest != null && options["timerFull"] == "true") expandedTimer = true
        persist {
            try {
                for (edit in editsToSave.values.toSet()) {
                    check(edit.saved.await()) { invalidNumberLabel }
                }
                trace?.mark("db_transaction_requested")
                val saved = if (wholeExercise) repo.completeExercise(item.id, restSeconds, wall, monotonic)
                    else repo.toggleSet(last.id, restSeconds, wall, monotonic, requestedDone = done)
                trace?.mark("db_transaction_complete")
                trace?.deadline(saved.timerEndsAt, saved.timerMonotonicMs)
                if (pendingChange === request) {
                    pendingChange = request.copy(committed = saved)
                    if (rest != null && saved.timerEndsAt == null) expandedTimer = wasExpanded
                }
            } finally {
                if (pendingChange === request) {
                    pendingChange = null
                    if (lastRestTrace === trace) lastRestTrace = null
                    trace?.mark("pending_cleared_rollback")
                    if (rest != null) expandedTimer = wasExpanded
                }
            }
            if (entryPresent.value) afterSave()
        }
    }
    fun remove(row: WorkoutSet) = write {
        if (edits.deleteSet(row.id) != null && fieldId == row.id) {
            fieldId = null
            undoInput = null
        }
    }
    var swipeSaving by remember(item.id) { mutableStateOf(false) }
    fun swipeSet(row: WorkoutSet, deleting: Boolean) {
        if (swipeSaving || pendingChange != null || fieldId != null || !editable) return
        swipeSaving = true
        val editsToSave = pendingInputs.filterKeys { it.first == row.id }.values.toSet()
        persist {
            val deleted = try {
                if (deleting) edits.deleteSet(row.id)
                else {
                    editsToSave.forEach { check(it.saved.await()) { invalidNumberLabel } }
                    edits.duplicateSetBelow(item.id, row.id)
                    null
                }
            } finally { swipeSaving = false }
            if (deleted != null && snackbar.showSnackbar(
                    recordResources.getString(R.string.set_swipe_deleted),
                    recordResources.getString(R.string.set_swipe_undo), duration = SnackbarDuration.Short,
                ) == SnackbarResult.ActionPerformed
            ) edits.restoreSet(deleted)
        }
    }
    BackHandler(fieldId != null) { closeKeyboard() }

    val done = remember(sets, options["includeWarmup"], options["includeDrop"]) { sets.filter { countsSet(it, options) } }
    val completedSets = remember(sets) { sets.filter { it.done } }
    val volume = remember(completedSets) { completedSets.sumOf { (it.weightMg ?: 0) * (it.reps ?: 0).toDouble() } }
    val maxWeight = remember(done) { done.mapNotNull { it.weightMg }.maxOrNull() }
    val maxRep = remember(done, options["formula"]) { done.mapNotNull { set ->
        val w = set.weightMg ?: return@mapNotNull null
        val r = set.reps ?: return@mapNotNull null
        FitnessMath.oneRm(w.toDouble(), r, options["formula"] ?: "Epley")?.toLong()
    }.maxOrNull() }
    val ready = displayedChange == null && restReady(workout, options[REST_NOTICE_MARKER])
    LaunchedEffect(ready) {
        if (ready && options["timerMinimize"] != "false") expandedTimer = false
    }
    LaunchedEffect(timerWorkout.timerSetId, options["timerFull"]) {
        if (wallDeadline != null && options["timerFull"] == "true" &&
            (remainingRest(RestClockSample.now()) ?: 0L) > 0L) expandedTimer = true
    }
    val d = WorkoutEntryDesign
    val type = MaterialTheme.typography
    val configuredRest = effectiveRestSeconds(sets.firstOrNull { !it.done }?.restSeconds, exerciseRest, restSeconds) * 1_000L
    val timerSet = remember(allSets, timerWorkout.timerSetId) { allSets.firstOrNull { it.id == timerWorkout.timerSetId } }
    val timerHasTime = wallDeadline != null || timerWorkout.timerRemainingMs != null
    val completedWithoutRest = displayedChange?.done == true && !timerHasTime
    val storedRest = restBudget(workout, options[REST_BUDGET]).takeIf {
        !completedWithoutRest && (timerSet == null || timerSet.instanceId == current || timerHasTime)
    }
    val defaultRest = storedRest ?: configuredRest
    val showVolume = options["showVolume"] != "false"
    val previousVolume = remember(recent) {
        recent.firstOrNull()?.sets?.filter { it.done }?.sumOf { (it.weightMg ?: 0L) * (it.reps ?: 0).toDouble() }
    }
    var timerSettings by rememberSaveable { mutableStateOf(false) }
    val initialSeconds = effectiveRestSeconds(timerSet?.restSeconds,
        allItems.firstOrNull { it.id == timerSet?.instanceId }?.let {
            it.configuredRestSeconds(options[exerciseRestKey(it.exerciseId)])
        }, restSeconds)
    val initialBudget = if (!timerHasTime || timerSet == null) defaultRest else initialSeconds * 1_000L
    val budget = displayedChange?.rest?.takeIf { it.monotonicMs == monotonicDeadline }?.durationMs
        ?: storedRest ?: initialBudget
    val restDisplay = remember(restClock, wallDeadline, monotonicDeadline, timerWorkout.timerRemainingMs, defaultRest, budget, ready) {
        derivedStateOf {
            restTimerDisplay(wallDeadline != null, remainingRest(restClock.value), defaultRest, budget, ready)
        }
    }
    val timerSource = when {
        displayedChange?.committed != null -> "committed"
        displayedChange != null -> "pending"
        else -> "room"
    }
    val timerActions = EntryTimerActions(workout.status == "ACTIVE", timerHasTime || workout.status == "ACTIVE",
        pendingChange != null, restStep,
        adjust = { seconds -> write {
            edits.adjustExerciseRest(item.id, seconds, boot, defaultRest)
        } },
        playPause = { write {
            val running = wallDeadline != null && (remainingRest(RestClockSample.now()) ?: 0L) > 0
            edits.timer(workout.id, if (running) "pause" else "startRest", defaultRest, boot)
        } },
        stop = { write {
            edits.timer(workout.id, "stop", currentBoot = boot)
        } })
    val exerciseIndex = allItems.indexOfFirst { it.id == current }.coerceAtLeast(0)
    Surface(color = d.background, contentColor = d.text) {
    Column(Modifier.fillMaxSize()) {
        val slide = remember(workout.id) { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val orderedIds = remember(allItems) { allItems.map { it.id } }
        val openExercise by rememberUpdatedState(selectItem)
        Column(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(current, fieldId, orderedIds) {
            if (fieldId != null || orderedIds.size < 2) return@pointerInput
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onHorizontalDrag = { _, delta -> distance += delta },
                onDragEnd = {
                    if (kotlin.math.abs(distance) < d.exerciseSwipeThreshold.toPx() || slide.isRunning) return@detectHorizontalDragGestures
                    val direction = if (distance < 0f) 1 else -1
                    val index = orderedIds.indexOf(current)
                    val next = orderedIds.getOrNull(index + direction)
                    if (index >= 0 && next != null) scope.launch {
                        slide.animateTo(-direction * d.exerciseSwipeDistance, tween(d.exerciseSwipeExit))
                        openExercise(next)
                        slide.snapTo(direction * d.exerciseSwipeDistance)
                        slide.animateTo(0f, tween(d.exerciseSwipeEnter))
                    }
                },
            )
        }) {
            EntryHeader({ if (isLive) elapsed(workout.elapsed(workoutClock, SystemClock.elapsedRealtime(), boot)) else workout.title },
                exerciseIndex, allItems.size, workout.status == "PAUSED", back) { showMenu = true }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().then(keypadViewport.measure())
            .graphicsLayer { translationX = slide.value * size.width }, state = listState,
            contentPadding = PaddingValues(horizontal = d.inset, vertical = d.headingGap)) {
            item {
                // Hiding the visual while editing must not move the set rows above the keypad.
                Box(if (fieldId == null) Modifier else Modifier.alpha(0f).clearAndSetSemantics { }) {
                    if (showDemo && demonstration != null) ExerciseStill(demonstration,
                        Modifier.fillMaxWidth().height(d.mediaHeight).padding(bottom = d.mediaGap))
                    else if (options["showMedia"] != "false") {
                        MuscleMap(muscles(item.primaryMuscle).toSet(), muscles(item.secondaryMuscle).toSet())
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.displayName(), Modifier.weight(1f), fontWeight = FontWeight.Bold, color = d.text,
                        style = type.headlineSmall.copy(fontSize = d.titleSize))
                    IconButton(onClick = { if (showDemo) demoOpen = true else tips = true }) {
                        val label = gymString(if (showDemo) R.string.exercise_visual else R.string.logging_tips)
                        EntryMark("info", d.muted, Modifier.size(d.icon).semantics { contentDescription = label })
                    }
                }
                val target = (muscles(item.primaryMuscle) + muscles(item.secondaryMuscle)).distinct()
                if (target.isNotEmpty()) Text(com.gymnote.app.ui.displayMuscles(target.joinToString(", ")),
                    color = d.muted, style = type.bodyMedium)
                if (showVolume) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(d.headingGap)) {
                        Text(buildAnnotatedString {
                            withStyle(SpanStyle(color = d.yellow)) { append(gymString(R.string.entry_volume_label)) }
                            append(" ")
                            append(displayWeight(volume.toLong(), unit))
                            withStyle(SpanStyle(color = d.muted)) { append(unit) }
                        }, color = d.text, style = type.bodyMedium, fontWeight = FontWeight.Bold)
                        previousVolume?.let { previous ->
                            val delta = volume - previous
                            val prefix = if (delta > 0) "▴ " else if (delta < 0) "▾ " else ""
                            val amount = displayWeight(kotlin.math.abs(delta).toLong(), unit)
                            val description = gymString(R.string.entry_volume_difference, prefix + amount, unit)
                            Text(prefix + amount + unit, Modifier.semantics { contentDescription = description },
                                color = if (delta > 0) d.green else if (delta < 0) d.loss else d.muted,
                                fontWeight = FontWeight.Bold, style = type.bodyMedium)
                        }
                    }
                }
                if (options["showNotes"] != "false") {
                    EntrySection(gymString(R.string.workout_note), pinnedVisible, { pinnedVisible = !pinnedVisible },
                        "▤", gymString(R.string.show_notes)) { noteOpen = true }
                    if (pinnedVisible) EntryPinnedNotes(exerciseNotes)
                }
                EntrySection(gymString(R.string.entry_set_details), details, { details = !details },
                    "?", gymString(R.string.logging_tips)) { tips = true }
                HorizontalDivider(color = d.cell)
                Row(Modifier.fillMaxWidth().padding(vertical = d.headingGap), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(d.cellGap)) {
                    Text(gymString(R.string.set), Modifier.weight(d.indexWeight), color = d.muted,
                        style = type.labelLarge.copy(fontSize = d.columnLabelSize, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                    Text(if (item.isTimedHold) "" else unit.uppercase(), Modifier.weight(d.inputWeight), color = d.muted,
                        style = type.labelLarge.copy(fontSize = d.columnLabelSize, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                    Text(if (item.isTimedHold) gymString(R.string.duration_seconds, "") else gymString(R.string.reps_short),
                        Modifier.weight(d.inputWeight), color = d.muted,
                        style = type.labelLarge.copy(fontSize = d.columnLabelSize, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                    Text(if (isLive) gymString(R.string.done) else "", Modifier.weight(d.doneWeight), color = d.muted,
                        style = type.labelLarge.copy(fontSize = d.columnLabelSize, fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
                    Spacer(Modifier.width(d.menuWidth))
                }
            }
            items(sets, key = { it.id }) { row ->
                val selected = row.id == fieldId
                SetRowSwipe(
                    enabled = editable && fieldId == null,
                    onDelete = { swipeSet(row, deleting = true) },
                    onCopy = { swipeSet(row, deleting = false) },
                    modifier = Modifier.animateItem(
                        fadeInSpec = tween(GymMotion.sets), placementSpec = tween(GymMotion.sets), fadeOutSpec = tween(GymMotion.sets)),
                ) {
                    Column(Modifier.fillMaxWidth().background(d.background).padding(bottom = d.cellRowGap)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(d.cellGap)) {
                            val corner = RoundedCornerShape(d.cellCorner)
                            val setNumber = row.position + 1
                            val completion = gymString(R.string.set_done_description, setNumber)
                            val menuLabel = gymString(R.string.set_menu_description, setNumber)
                            val done = pendingChange?.takeIf { row.id in it.setIds }?.done ?: row.done
                            val mark = setTypeMarks[row.type]
                            val regular = row.type == "일반"
                            val colors = MaterialTheme.colorScheme
                            val light = colors.surface.luminance() > 0.5f
                            val label = if (regular) setNumber.toString() else mark?.letter ?: optionLabel(row.type)
                            val labelColor = when {
                                regular -> if (light) colors.onSurface else d.text
                                done -> mark?.done ?: d.text
                                else -> mark?.pending ?: d.muted
                            }
                            val typeDescription = optionLabel(row.type)
                            Box(Modifier.weight(d.indexWeight).heightIn(min = d.cellHeight).clip(corner)
                                .background(if (regular && light) colors.surfaceVariant else d.cell)
                                .clickable(enabled = editable) { detailSet = row.id to "type" },
                                contentAlignment = Alignment.Center) {
                                Text(label, color = labelColor,
                                    modifier = if (row.type == "일반") Modifier else Modifier.clearAndSetSemantics {
                                        contentDescription = "$setNumber · $typeDescription"
                                    },
                                    fontWeight = FontWeight.SemiBold, style = type.titleMedium.copy(fontSize = d.cellText), maxLines = 1)
                            }
                            if (item.isTimedHold) {
                                Spacer(Modifier.weight(d.inputWeight))
                                val duration = row.holdMillis(holdClock)?.let(::elapsed).orEmpty()
                                Text(duration.ifBlank { "—" }, Modifier.weight(d.inputWeight), textAlign = TextAlign.Center,
                                    color = d.text, style = type.titleMedium)
                            } else {
                            SetCell(if (selected && fieldWeight) input else displayWeight(row.weightMg, unit),
                                gymString(R.string.set_weight_description, setNumber, unit),
                                selected && fieldWeight, editable, { focus(row, true) },
                                { bulkDialog = row to true }, Modifier.weight(d.inputWeight).then(
                                    if (selected && fieldWeight) keypadViewport.measureField(KeypadField(row.id, true)) else Modifier))
                            SetCell(if (selected && !fieldWeight) input else row.reps?.toString().orEmpty(),
                                gymString(R.string.set_reps_description, setNumber),
                                selected && !fieldWeight, editable, { focus(row, false) },
                                { bulkDialog = row to false }, Modifier.weight(d.inputWeight).then(
                                    if (selected && !fieldWeight) keypadViewport.measureField(KeypadField(row.id, false)) else Modifier))
                            }
                            if (isLive && item.isTimedHold && !row.done && row.startedAt == null) {
                                val start = gymString(R.string.next_set_start)
                                IconButton(onClick = { write { repo.markNextSetStarted(workout.id, item.id, row.id) } },
                                    enabled = workout.status == "ACTIVE" && !holdRunning, modifier = Modifier.weight(d.doneWeight)) {
                                    EntryMark("play", d.accent, Modifier.size(d.setMenuIcon).semantics { contentDescription = start })
                                }
                            } else if (isLive) {
                                SetDoneCell(done, editable && pendingChange == null, completion,
                                    Modifier.weight(d.doneWeight), rpe = row.rpe, rir = options["useRir"] == "true") {
                                    submitSetChange(listOf(row), !row.done) {
                                        if (fieldId == row.id) closeKeyboard()
                                        if (!row.done) reportCompletion(listOf(row), moveWithinPair = options["autoNext"] != "false")
                                    }
                                }
                            } else Spacer(Modifier.weight(d.doneWeight))
                            IconButton(onClick = { setMenu = row }, enabled = editable, modifier = Modifier.width(d.menuWidth)) {
                                EntryMark("more", d.muted, Modifier.size(d.setMenuIcon).semantics { contentDescription = menuLabel })
                            }
                        }
                        if (details) EntrySetSummary(row, exerciseRest ?: restSeconds, editable,
                            edit = { detailSet = row.id to it })
                    }
                }
            }
            item {
                val pending = sets.filterNot { it.done }
                val canComplete = pendingChange == null && workout.status == "ACTIVE" && pending.isNotEmpty() &&
                    (!item.isTimedHold || pending.singleOrNull()?.startedAt != null)
                Row(Modifier.fillMaxWidth()) {
                    EntryAction(gymString(R.string.entry_add_set), "plus", d.accent, editable,
                        { write { edits.addSet(item.id) } }, Modifier.weight(1f))
                    EntryAction(gymString(R.string.entry_remove_set), "minus", d.yellow, editable && sets.isNotEmpty(),
                        { sets.lastOrNull()?.let(::remove) }, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    EntryAction(gymString(R.string.entry_complete_sets), "doubleCheck", d.green, canComplete, {
                        submitSetChange(pending, done = true, wholeExercise = true) {
                            closeKeyboard()
                            reportCompletion(pending)
                        }
                    }, Modifier.weight(1f))
                    EntryAction(gymString(R.string.entry_complete_exercise), "check", d.text,
                        pendingChange == null && workout.status == "ACTIVE" && sets.isNotEmpty() && (pending.isEmpty() || canComplete), {
                            if (pending.isNotEmpty()) submitSetChange(pending, done = true, wholeExercise = true) {
                                closeKeyboard()
                                reportCompletion(pending)
                                back()
                            } else {
                                closeKeyboard()
                                back()
                            }
                        }, Modifier.weight(1f))
                }
                suggestion?.let { proposal ->
                    ProgressionPanel(proposal, unit, options["useRir"] == "true",
                        canApply = workout.status == "ACTIVE" && pendingChange == null && fieldId == null) {
                        write {
                            val before = smart.applyRecommendation(item, proposal, unit)
                            undoable(before, recordResources.getString(R.string.progression_applied))
                        }
                    }
                }
                Column {
                    HorizontalDivider()
                    Text(gymString(R.string.current_record), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val weightUnit = if (unit == "lb") "lbs" else "kg"
                        fun recordWeight(value: Long?) = value?.let {
                            val kg = java.math.BigDecimal.valueOf(it, 6)
                            val rounding = java.math.RoundingMode.HALF_UP
                            val number = if (unit == "lb") kg.divide(java.math.BigDecimal("0.45359237"), 2, rounding)
                                else kg.setScale(2, rounding)
                            number.stripTrailingZeros().toPlainString()
                        } ?: "—"
                        listOf(
                            Triple(gymString(R.string.entry_record_1rm), recordWeight(maxRep), weightUnit),
                            Triple(gymString(R.string.entry_record_max_weight), recordWeight(maxWeight), weightUnit),
                            Triple(gymString(R.string.entry_record_total_volume), recordWeight(volume.toLong().takeIf { completedSets.any { it.weightMg != null } }), weightUnit),
                            Triple(gymString(R.string.entry_record_total_reps), completedSets.sumOf { it.reps ?: 0 }.toString(), gymString(R.string.entry_record_rep_unit)),
                        ).forEach { (label, number, suffix) ->
                            Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(buildAnnotatedString {
                                    append(number)
                                    withStyle(SpanStyle(color = d.accent, fontSize = 12.sp)) { append(" $suffix") }
                                }, fontWeight = FontWeight.Bold, color = Color.White,
                                    fontSize = 18.sp, lineHeight = 22.sp, textAlign = TextAlign.Center)
                                Text(label, color = d.muted, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                val visibleRecent = if (otherPlace) recent.filter { it.gymId != workout.gymId } else recent
                EntryRecentRecords(visibleRecent, unit, workout.status == "ACTIVE") { replaceSets = it }
                if (isLive && (otherPlace || recent.any { it.gymId != workout.gymId })) {
                    TextButton(onClick = { otherPlace = !otherPlace }) {
                        Text(gymString(if (otherPlace) R.string.entry_all_places_records else R.string.entry_other_place_records))
                    }
                }
                if (isLive) ExerciseVideos(repo.db, item.exerciseId)
                WorkoutStatsRow(gymString(R.string.stats_exercise_detail), d.accent, openStats)
            }
        }
        }
        SnackbarHost(snackbar)
        if (field != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { directInput = true }) { Text(gymString(R.string.direct_entry)) }
            }
        }
        if (isLive) {
            EntryRestBar(restDisplay, timerWorkout.timerSetId, { expandedTimer = true }, timerActions, timerTrace, timerSource,
                keypadViewport, ::closeKeyboard)
        }
        val step = options["stepMg:${item.exerciseId}"]?.toLongOrNull()
        AnimatedWorkoutKeypad(keypadViewport) {
            WorkoutKeypad(
                fieldWeight, options, keyAmounts(options, fieldWeight, displayWeight(step, unit).toDoubleOrNull()),
                digit = { character -> update(if (selectAll) character else input + character) },
                erase = { update(if (selectAll) "" else input.dropLast(1)) },
                increment = { amount ->
                    val currentValue = input.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
                    update((currentValue + amount.toBigDecimal()).max(java.math.BigDecimal.ZERO).stripTrailingZeros().toPlainString())
                },
                move = ::moveField, confirm = {
                    if (!validFinalInput(input)) error = invalidNumberLabel
                    else if (!fieldWeight && sets.lastOrNull()?.id == fieldId) closeKeyboard()
                    else moveField(1)
                }
            )
        }
    }
    }

    if (directInput && field != null) {
        DirectSetInput(input, fieldWeight, { directInput = false }) { value ->
            if (validFinalInput(value)) {
                update(value)
                directInput = false
                closeKeyboard()
            } else error = invalidNumberLabel
        }
    }

    if (showMenu) EntryOptionSheet(item.displayName(), { showMenu = false }) {
        EntryOptionRow("weight", gymString(R.string.entry_change_unit, unit), unit.uppercase()) {
            unit = if (unit == "kg") "lb" else "kg"; fieldId = null; showMenu = false
        }
        EntryOptionRow("play", gymString(R.string.exercise_visual), enabled = showDemo) {
            showMenu = false
            demoOpen = true
        }
        EntryOptionRow("timer", gymString(R.string.rest_by_exercise),
            gymString(R.string.duration_seconds, (exerciseRest ?: restSeconds).toString())) {
            showMenu = false; detailSet = item.id to "exerciseRest"
        }
        EntryOptionRow("replace", gymString(R.string.entry_choose_past_sets),
            enabled = workout.status == "ACTIVE" && recent.isNotEmpty()) {
            showMenu = false
            pickRecent = true
        }
        EntryOptionRow("replace", gymString(R.string.replace_exercise), enabled = editable) {
            showMenu = false
            closeKeyboard()
            if (sets.any { it.done }) confirmReplacement = true else replace()
        }
        EntryOptionRow("check", gymString(R.string.rep_and_step_targets), enabled = editable) {
            showMenu = false
            configureTarget = true
        }

    }
    if (pickRecent) EntryOptionSheet(gymString(R.string.entry_choose_past_sets), { pickRecent = false }) {
        recent.forEach { record ->
            EntryOptionRow("replace", record.date, gymString(R.string.item_count, record.sets.size)) {
                pickRecent = false
                replaceSets = record
            }
        }
    }
    if (demoOpen && showDemo) Options(item.displayName(), { demoOpen = false }) {
        ExerciseVisualPreview(demonstration, item.exerciseId, item.displayName())
    }
    if (confirmReplacement) Confirm(gymString(R.string.replace_exercise),
        gymString(R.string.remove_exercise_prompt, item.displayName()), { confirmReplacement = false }, {
            confirmReplacement = false
            replace()
        }, gymString(R.string.replace))
    setMenu?.let { row ->
        EntrySetMenu(item.displayName(), row, row.position + 1, displayWeight(row.weightMg, unit),
            row.reps?.toString().orEmpty(), unit, options["useRir"] == "true", exerciseRest ?: restSeconds,
            close = { setMenu = null },
            edit = { mode -> setMenu = null; detailSet = row.id to mode },
            remove = { setMenu = null; remove(row) },
            insertBefore = { setMenu = null; write { edits.addSet(item.id, row.id) } },
            target = if (row.isProgressionSet() && !row.done && item.weightMode == "external" && !item.isTimedHold) {
                { setMenu = null; configureSetId = row.id }
            } else null,
            start = if (workout.status == "ACTIVE" && pendingChange == null &&
                row.id == sets.firstOrNull { !it.done }?.id && row.startedAt == null
            ) {
                { setMenu = null; write { repo.markNextSetStarted(workout.id, item.id, row.id) } }
            } else null,
            plates = if (options["showPlates"] != "false" && workout.gymId != null && item.equipment == "바벨") {
                { setMenu = null; showPlates = true }
            } else null)
    }
    replaceSets?.let { record ->
        EntryReplaceSetsDialog(replacingSets, { replaceSets = null }) {
            if (!replacingSets) {
                replacingSets = true
                write {
                    try {
                        smart.replaceWithRecentSets(item, record)
                        fieldId = null
                        undoInput = null
                        replaceSets = null
                    } finally {
                        replacingSets = false
                    }
                }
            }
        }
    }
    ExpandedEntryRestTimer(
        expandedTimer && isLive, restDisplay,
        wallDeadline, monotonicDeadline, timerWorkout.timerSetId,
        exerciseRest, timerActions, timerTrace, timerSource,
        prOverlay, onRestDialogVisible,
        close = { expandedTimer = false; timerSettings = false },
        settings = { timerSettings = true },
        preset = { seconds ->
            write { edits.setExerciseRest(item.id, seconds ?: 0, restSeconds, boot) }
        }
    )
    if (timerSettings && expandedTimer && isLive) RestSetting(gymString(R.string.rest_time), exerciseRest,
        { timerSettings = false }) { value ->
        write {
            edits.setExerciseRest(item.id, value, restSeconds, boot)
            timerSettings = false
        }
    }
    if (error.isNotBlank()) AlertDialog(onDismissRequest = { error = "" }, text = { Text(error) },
        confirmButton = { TextButton(onClick = { error = "" }) { Text(gymString(R.string.confirm)) } })
    if (noteOpen) ExerciseNotes(repo.db, item.exerciseId, item.displayName(), exerciseNotes, options["noteHelpClosed"] != "true") { noteOpen = false }
    bulkDialog?.let { (row, weight) ->
        val scopes = listOf("one" to "현재 세트", "all" to "모든 미완료 세트", "next" to "현재 이후 미완료 세트")
        DetailChoices(if (weight) "중량 변경 범위" else "횟수 변경 범위", scopes.map { it.second },
            scopes.indexOfFirst { it.first == if (row.id == fieldId) inputScope else "one" },
            { bulkDialog = null }) { index ->
            bulkDialog = null
            focus(row, weight, scopes[index].first)
        }
    }
    val targetRow = sets.find { it.id == configureSetId && !it.done && it.isProgressionSet() }
    if (configureTarget || targetRow != null) {
        TrainingTarget(target, targetRow, unit, routineTarget, { configureTarget = false; configureSetId = null }) { plan, asDefault ->
            write {
                smart.saveTarget(item, plan, asDefault, targetRow?.id)
                configureTarget = false
                configureSetId = null
            }
        }
    }
    if (showPlates) {
        val gym = gyms.find { it.id == workout.gymId }
        val target = field?.weightMg ?: sets.firstNotNullOfOrNull { it.weightMg }
        val plates = if (gym != null && target != null) plateLoad(target, gym) else null
        AlertDialog(onDismissRequest = { showPlates = false }, title = { Text(gymString(R.string.plate_setup)) }, text = {
            Column {
                if (plates == null) Text(gymString(R.string.check_plate_settings))
                else {
                    Text("실제 중량 ${displayWeight(plates.total * 1000L, unit)} $unit")
                    plates.eachSide.forEach { (grams, count) ->
                        Text("한쪽 ${displayWeight(grams * 1000L, unit)} $unit × $count")
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { showPlates = false }) { Text(gymString(R.string.close)) } })
    }
    if (tips) EntryLoggingTips { tips = false }
    detailSet?.let { (id, mode) ->
        val row = sets.find { it.id == id }
        if (mode == "exerciseRest") RestSetting("운동별 휴식 시간", exerciseRest, { detailSet = null }) { value ->
            write { edits.setExerciseRest(item.id, value, restSeconds, boot); detailSet = null }
        } else if (row != null) SetDetails(row, mode, options["useRir"] == "true", exerciseRest ?: restSeconds,
            { detailSet = null }) { edit ->
            write {
                edits.changeSet(id, edit)
                if (mode == "grip" || mode == "rest") details = true
                detailSet = null
            }
        }
    }
}




@Composable
internal fun EntryPinnedNotes(notes: List<Note>) {
    val style = MaterialTheme.typography.bodySmall
    val pinned = notes.filter { it.pinned }
    if (pinned.isEmpty()) Text(gymString(R.string.no_pinned_notes), style = style)
    pinned.forEach { Text(it.text.ifBlank { "첨부 메모" }, style = style) }
}

@Composable
internal fun EntryLoggingTips(close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(gymString(R.string.logging_tips)) },
        text = { Text(gymString(R.string.logging_tip_instructions)) },
        confirmButton = { TextButton(onClick = close) { Text(gymString(R.string.close)) } })
}

@Composable
internal fun EntrySetSummary(
    row: WorkoutSet, effectiveRest: Int, editable: Boolean, edit: (String) -> Unit,
    showTypeAndRpe: Boolean = false, rir: Boolean = false,
) {
    val d = WorkoutEntryDesign
    Row(Modifier.fillMaxWidth().heightIn(min = d.detailHeight),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        val grip = optionLabel(row.grip)
        val gripLabel = gymString(R.string.grip_type_label)
        Row(Modifier.heightIn(min = d.detailHeight).clickable(enabled = editable, role = Role.Button) {
            edit("grip")
        }.semantics { contentDescription = gripLabel }, verticalAlignment = Alignment.CenterVertically) {
            Text(grip.ifBlank { gripLabel }, color = d.text, fontWeight = FontWeight.SemiBold,
                fontSize = d.detailText)
        }
        val setting = gymString(R.string.set_rest_setting)
        val seconds = row.restSeconds ?: effectiveRest
        val ink = if (row.restSeconds != null) d.yellow else d.muted
        Row(Modifier.heightIn(min = d.detailHeight).clickable(enabled = editable, role = Role.Button) {
            edit("rest")
        }.semantics { contentDescription = setting }, verticalAlignment = Alignment.CenterVertically) {
            Text("${seconds}s", color = ink, fontWeight = FontWeight.SemiBold, fontSize = d.detailText)
            Spacer(Modifier.width(d.headingGap))
            Box(Modifier.width(d.menuWidth), contentAlignment = Alignment.Center) {
                EntryMark("timer", ink, Modifier.size(d.icon))
            }
        }
    }
    if (showTypeAndRpe && (row.type != "일반" || row.rpe != null)) {
        val exertion = row.rpe?.let { "${if (rir) "RIR" else "RPE"} ${labelAmount(displayedExertion(it, rir))}" }
        Text(listOfNotNull(optionLabel(row.type).takeIf { row.type != "일반" }, exertion).joinToString(" · "),
            fontSize = d.detailText, color = d.muted)
    }
}

@Composable
internal fun EntrySetMenu(
    exercise: String, row: WorkoutSet, number: Int, weight: String, reps: String, unit: String,
    rir: Boolean, effectiveRest: Int, close: () -> Unit, edit: (String) -> Unit,
    remove: () -> Unit, insertBefore: () -> Unit, target: (() -> Unit)? = null,
    start: (() -> Unit)? = null, plates: (() -> Unit)? = null,
) {
    val title = gymString(R.string.entry_set_sheet_title, exercise, number, weight.ifBlank { "—" }, unit, reps.ifBlank { "—" })
    EntryOptionSheet(title, close) {
        EntryOptionRow("dumbbell", gymString(R.string.set_type_label), optionLabel(row.type)) { edit("type") }
        EntryOptionRow("hand", gymString(R.string.grip_type_label), optionLabel(row.grip)) { edit("grip") }
        val exertion = row.rpe?.let { labelAmount(displayedExertion(it, rir)) }.orEmpty()
        EntryOptionRow("rpe", if (rir) "RIR" else gymString(R.string.entry_rpe_label), exertion) { edit("rpe") }
        val targetRest = gymString(R.string.duration_seconds, (row.restSeconds ?: effectiveRest).toString())
        val actualRest = row.actualRestMs?.let { "실제 휴식 ${elapsed(it)}" }
            ?: row.completionIntervalMs?.let { "완료 간격 ${elapsed(it)}" }
        EntryOptionRow("timer", gymString(R.string.set_rest_setting),
            listOfNotNull(targetRest, actualRest).joinToString(" · ")) { edit("rest") }
        if (target != null) EntryOptionRow("check", gymString(R.string.progression_set_target), select = target)
        if (start != null) EntryOptionRow("timer", gymString(R.string.next_set_start), select = start)
        if (plates != null) EntryOptionRow("weight", gymString(R.string.plate_setup), select = plates)
        EntryOptionRow("minus", gymString(R.string.entry_remove_set), select = remove)
        EntryOptionRow("plus", gymString(R.string.copy_previous_set), select = insertBefore)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SetCell(
    value: String, label: String, selected: Boolean, enabled: Boolean,
    click: () -> Unit, longClick: (() -> Unit)?, modifier: Modifier,
    fontSize: TextUnit = WorkoutEntryDesign.cellText,
) {
    val d = WorkoutEntryDesign
    val empty = gymString(R.string.set_empty_description)
    Box(modifier.heightIn(min = d.cellHeight).clip(RoundedCornerShape(d.cellCorner))
        .background(d.cell)
        .then(if (selected && enabled) Modifier.border(d.doneBorder, d.muted, RoundedCornerShape(d.cellCorner)) else Modifier)
        .semantics {
            contentDescription = label
            stateDescription = value.ifEmpty { empty }
        }
        .combinedClickable(enabled = enabled, onLongClick = longClick,
            onLongClickLabel = gymString(R.string.set_entry_range), onClick = click),
        contentAlignment = Alignment.Center) {
        Text(value.ifEmpty { "—" }, color = d.text,
            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize),
            maxLines = 1)
    }
}

@Composable
internal fun SetDoneCell(done: Boolean, enabled: Boolean, label: String, modifier: Modifier, rpe: Double? = null, rir: Boolean = false,
    toggle: () -> Unit,
) {
    val d = WorkoutEntryDesign
    val corner = RoundedCornerShape(d.cellCorner)
    Box(modifier.heightIn(min = d.cellHeight).clip(corner).background(d.cell)
        .then(if (done) Modifier.border(d.doneBorder, d.accent, corner) else Modifier)
        .toggleable(done, enabled = enabled, role = Role.Checkbox) { toggle() }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        if (rpe != null) {
            Text(labelAmount(displayedExertion(rpe, rir)), color = if (done) d.accent else d.muted,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        } else AnimatedVisibility(done, enter = GymMotion.pulseIn(),
            exit = scaleOut(tween(GymMotion.pulse), targetScale = .94f) + fadeOut(tween(GymMotion.pulse))) {
            EntryMark("check", d.accent, Modifier.size(d.doneIcon))
        }
    }
}

@Composable
private fun DirectSetInput(initial: String, weight: Boolean, close: () -> Unit, save: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    val requester = remember { FocusRequester() }
    AlertDialog(onDismissRequest = close, title = { Text(gymString(if (weight) R.string.enter_weight else R.string.enter_reps)) },
        text = {
            OutlinedTextField(value, { next -> if (validSetNumber(next, weight)) value = next },
                modifier = Modifier.fillMaxWidth().focusRequester(requester), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = if (weight) KeyboardType.Decimal else KeyboardType.Number))
            LaunchedEffect(Unit) { requester.requestFocus() }
        },
        confirmButton = { TextButton(onClick = { save(value) }, enabled = validSetNumber(value, weight, final = true)) { Text(gymString(R.string.save)) } },
        dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } })
}

