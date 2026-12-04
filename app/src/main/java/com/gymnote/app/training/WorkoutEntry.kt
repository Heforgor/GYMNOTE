package com.gymnote.app.training

import com.gymnote.app.ui.exerciseName
import com.gymnote.app.ui.currentGymResources
import com.gymnote.app.ui.displayName
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.metrics.FitnessMath
import com.gymnote.app.ui.LocalOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutEntry(
    workout: Workout, item: WorkoutExercise, allItems: List<WorkoutExercise>, allSets: List<WorkoutSet>,
    repo: GymRepository, edits: TrainingEdits, back: () -> Unit,
    advance: (Boolean) -> Unit, previous: () -> Unit, selectItem: (String) -> Unit,
    notifyPr: (String) -> Unit, add: () -> Unit, replace: () -> Unit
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
    var deleteSet by remember { mutableStateOf<WorkoutSet?>(null) }
    var detailSet by remember { mutableStateOf<Pair<String, String>?>(null) }
    var noteOpen by rememberSaveable(current) { mutableStateOf(false) }
    var pinnedVisible by rememberSaveable(current) { mutableStateOf(false) }
    var details by rememberSaveable(current) { mutableStateOf(false) }
    var tips by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val smart = remember(repo.db) { SmartTraining(repo.db) }
    val records = remember(repo.db) { LiveRecords(repo.db) }
    val recordResources = currentGymResources()
    val removedSetLabel = gymString(R.string.entry_set_deleted)
    val invalidNumberLabel = gymString(R.string.entry_number_required)
    val undoLabel = gymString(R.string.exercise_undo_remove)
    val gyms by remember(repo.db) { repo.dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    var showPrior by rememberSaveable(current) { mutableStateOf(false) }
    var otherPlace by rememberSaveable(current) { mutableStateOf(false) }
    var prior by remember { mutableStateOf<PriorExercise?>(null) }
    var configureTarget by rememberSaveable(current) { mutableStateOf(false) }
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
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val restSeconds = options["restSeconds"]?.toIntOrNull()?.coerceIn(0, 600) ?: 60
    val restStep = restAdjustment(options["restLiveStep"], 5)
    val editable = workout.status != "PAUSED"
    val isLive = workout.status in listOf("ACTIVE", "PAUSED")
    val visuals = rememberExerciseVisuals()
    val demonstration = visuals[item.exerciseId]
    val showDemo = options["showWorkoutDemo"] != "false"
    val showRecent = isLive && options["showRecentExercise"] != "false"
    val includeWarmup = options["includeWarmup"] == "true"
    val includeDrop = options["includeDrop"] != "false"
    val recent by key(item.exerciseId, item.weightMode, workout.date, showRecent, includeWarmup, includeDrop) {
        produceState(emptyList()) {
            if (showRecent) value = repo.dao.recentExercise(item.exerciseId, item.weightMode, workout.date,
                includeWarmup, includeDrop)
        }
    }
    val field = sets.find { it.id == fieldId }
    LaunchedEffect(fieldId) {
        val index = sets.indexOfFirst { it.id == fieldId }
        if (index >= 0) listState.scrollToItem(index + 1)
    }
    LaunchedEffect(showPrior, item.id, otherPlace, workout.gymId) {
        if (showPrior) prior = smart.previous(workout, item, otherPlace)
    }
    LaunchedEffect(workout.id) {
        while (true) { now = System.currentTimeMillis(); delay(250) }
    }
    val view = LocalView.current
    DisposableEffect(view, workout.status, options["keepScreen"]) {
        val original = view.keepScreenOn
        view.keepScreenOn = workout.status == "ACTIVE" && options["keepScreen"] != "false"
        onDispose { view.keepScreenOn = original }
    }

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
        write {
            smart.applyInput(id, unit, value, weight, changeScope)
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
        val available = sets.filterNot { it.done }
        val index = available.indexOfFirst { it.id == fieldId }
        if (index < 0) return
        val offset = index * 2 + (if (fieldWeight) 0 else 1) + step
        if (offset in 0 until available.size * 2) {
            closeKeyboard()
            focus(available[offset / 2], offset % 2 == 0)
        }
    }
    fun completed() {
        fieldId = null
        if (options["autoNext"] != "false") advance(true)
    }
    suspend fun navigateAfterCompletion() {
        val banners = records.afterCompletion(item).map { record ->
            val metric = recordResources.getString(when (record.kind) {
                "weight" -> R.string.record_max_weight
                "1rm" -> R.string.estimated_1rm
                "volume" -> R.string.record_volume_per_exercise
                "dailyVolume" -> R.string.record_volume_per_day
                else -> R.string.pr_reps_same_weight
            })
            val value = if (record.kind.startsWith("reps:"))
                recordResources.getString(R.string.completed_rep_count, record.value.toInt())
            else "${displayWeight((record.value * 1_000_000).toLong(), record.unit)} ${record.unit}"
            val name = exerciseName(item.nameKo, item.nameEn, options["language"])
            recordResources.getString(R.string.personal_record_message,
                if (record.kind == "dailyVolume") recordResources.getString(R.string.all_exercises) else name, metric, value)
        }
        if (banners.isNotEmpty()) notifyPr(banners.joinToString("\n"))
        val target = repo.dao.workout(workout.id)?.activeInstanceId
        if (item.groupId != null && target != null && current != target) {
            fieldId = null
            selectItem(target)
        } else if (repo.dao.rows(item.id).all { it.done }) completed()
    }
    fun remove(row: WorkoutSet) = write {
        val removed = edits.deleteSet(row.id)
        if (removed != null) {
            if (fieldId == row.id) fieldId = null
            if (snackbar.showSnackbar(removedSetLabel, undoLabel, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
                edits.restoreSet(removed)
            }
        }
    }
    BackHandler(fieldId != null) { closeKeyboard() }

    val done = remember(sets, options["includeWarmup"], options["includeDrop"]) { sets.filter { countsSet(it, options) } }
    val volume = remember(done) { done.sumOf { (it.weightMg ?: 0) * (it.reps ?: 0).toDouble() } }
    val maxWeight = remember(done) { done.mapNotNull { it.weightMg }.maxOrNull() }
    val maxRep = remember(done, options["formula"]) { done.mapNotNull { set ->
        val w = set.weightMg ?: return@mapNotNull null
        val r = set.reps ?: return@mapNotNull null
        FitnessMath.oneRm(w.toDouble(), r, options["formula"] ?: "Epley")?.toLong()
    }.maxOrNull() }
    val completedAll = remember(allSets) { allSets.count { it.done } }
    val total = allSets.size
    val restMs = workout.restRemaining(now, SystemClock.elapsedRealtime(), boot)
    val overtime = restMs != null && restMs < 0
    LaunchedEffect(overtime) { if (overtime && options["timerMinimize"] != "false") expandedTimer = false }
    LaunchedEffect(workout.timerSetId, options["timerFull"]) {
        if (workout.timerEndsAt != null && options["timerFull"] == "true" && !overtime) expandedTimer = true
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().pointerInput(current, fieldId) {
            if (fieldId != null) return@pointerInput
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onHorizontalDrag = { change, delta -> change.consume(); distance += delta },
                onDragEnd = {
                    if (distance < -44.dp.toPx()) advance(false)
                    if (distance > 44.dp.toPx()) previous()
                }
            )
        }) {
            TitleBar(if (isLive) elapsed(workout.elapsed(now, SystemClock.elapsedRealtime(), boot)) else workout.title, back) {
                if (isLive) Text("$completedAll/$total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                val menuLabel = gymString(R.string.more)
                TextButton(onClick = { showMenu = true }, modifier = Modifier.semantics { contentDescription = menuLabel }) {
                    Text("•••")
                }
            }
        }
        if (isLive && total > 0) LinearProgressIndicator(progress = { completedAll.toFloat() / total },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            if (fieldId == null) item {
                if (showDemo && demonstration != null) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { demoOpen = true },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExerciseThumbnail(demonstration, 48.dp)
                        Column {
                            Text(gymString(R.string.exercise_visual))
                            ExerciseVisualCredit(demonstration)
                        }
                    }
                } else if (options["showMedia"] != "false") {
                    MuscleMap(muscles(item.primaryMuscle).toSet(), muscles(item.secondaryMuscle).toSet())
                }
            }
            item {
                Text(item.displayName(), style = MaterialTheme.typography.titleLarge)
                if (options["showVolume"] != "false") Text(gymString(R.string.entry_volume, displayWeight(volume.toLong(), unit), unit),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                if (options["showNotes"] != "false") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { pinnedVisible = !pinnedVisible }) { Text("${if (pinnedVisible) "⌄" else "›"} ${gymString(R.string.workout_note)}") }
                        TextButton(onClick = { noteOpen = true }) { Text(gymString(R.string.show_notes)) }
                    }
                    if (pinnedVisible) {
                        val pinned = exerciseNotes.filter { it.pinned }
                        if (pinned.isEmpty()) Text(gymString(R.string.no_pinned_notes), style = MaterialTheme.typography.bodySmall)
                        pinned.forEach { Text(it.text.ifBlank { "첨부 메모" }, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { details = !details }) { Text("${if (details) "⌄" else "›"} ${gymString(R.string.entry_set_details)}") }
                    TextButton(onClick = { tips = true }) { Text("?") }
                }
                if (options["showComparison"] != "false") {
                    TextButton(onClick = { showPrior = !showPrior }) {
                        Text("${if (showPrior) "⌄" else "›"} ${gymString(R.string.previous_comparison)}")
                    }
                    if (showPrior) {
                        val proposal = if (options["enableOverload"] != "false" && !otherPlace) {
                            overload(
                                prior?.sets.orEmpty(),
                                options["overloadMin:${item.exerciseId}"]?.toIntOrNull(),
                                options["overloadMax:${item.exerciseId}"]?.toIntOrNull(),
                                options["stepMg:${item.exerciseId}"]?.toLongOrNull()
                            )
                        } else null
                        PriorPanel(prior, gyms.find { it.id == prior?.workout?.gymId }?.name, !otherPlace, unit, done,
                            proposal,
                            { prior = null; otherPlace = !otherPlace },
                            { prior?.let { previous -> write { undoable(smart.applyValues(item, previous), "이전 값을 적용했습니다.") } } },
                            { proposal?.let { new -> write {
                                undoable(smart.applyRecommendation(item, new.weight), "제안 중량을 미완료 세트에 적용했습니다.")
                            } } })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(gymString(R.string.set), Modifier.weight(.7f), style = MaterialTheme.typography.labelMedium)
                    Text(unit.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Text(gymString(R.string.reps_short), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                    Text(if (isLive) gymString(R.string.done) else "", Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(48.dp))
                }
            }
            items(sets, key = { it.id }) { row ->
                val selected = row.id == fieldId
                val dismissal = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
                    if (value == SwipeToDismissBoxValue.EndToStart && editable && options["swipeDelete"] == "true") remove(row)
                    false
                })
                SwipeToDismissBox(dismissal, backgroundContent = {}, enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = editable && options["swipeDelete"] == "true") {
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 47.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { detailSet = row.id to "type" }, modifier = Modifier.weight(.7f),
                                enabled = editable, contentPadding = PaddingValues(0.dp)) {
                                Text(if (row.type == "일반") "${row.position + 1}" else optionLabel(row.type), maxLines = 1)
                            }
                            val setNumber = row.position + 1
                            val completion = gymString(R.string.set_done_description, setNumber)
                            val menuLabel = gymString(R.string.set_menu_description, setNumber)
                            SetCell(if (selected && fieldWeight) input else displayWeight(row.weightMg, unit), gymString(R.string.set_weight_description, setNumber, unit),
                                selected && fieldWeight, editable && !row.done, { focus(row, true) }, { bulkDialog = row to true }, Modifier.weight(1f))
                            SetCell(if (selected && !fieldWeight) input else row.reps?.toString().orEmpty(), gymString(R.string.set_reps_description, setNumber),
                                selected && !fieldWeight, editable && !row.done, { focus(row, false) }, { bulkDialog = row to false }, Modifier.weight(1f))
                            if (isLive) Checkbox(row.done, {
                                write {
                                    repo.toggleSet(row.id, restSeconds)
                                    if (!row.done) navigateAfterCompletion()
                                }
                            }, modifier = Modifier.width(56.dp).semantics { contentDescription = completion }, enabled = editable)
                            else Spacer(Modifier.width(56.dp))
                            TextButton(onClick = { setMenu = row },
                                modifier = Modifier.width(48.dp).semantics { contentDescription = menuLabel },
                                enabled = editable) { Text("•••") }
                        }
                        if (details) {
                            val exertion = row.rpe?.let { if (options["useRir"] == "true") "RIR ${labelAmount(10 - it)}" else "RPE ${labelAmount(it)}" }
                            val restDetail = row.actualRestMs?.let { "실제 휴식 ${elapsed(it)}" }
                                ?: row.completionIntervalMs?.let { "완료 간격 ${elapsed(it)}" }
                            Text(listOfNotNull(row.grip?.let { optionLabel(it) }, exertion, row.restSeconds?.let { "목표 휴식 ${it}초" },
                                restDetail).joinToString(" · "),
                                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { write { edits.addSet(item.id) } }, enabled = editable) { Text(gymString(R.string.more_sets)) }
                    if (workout.status == "ACTIVE") TextButton(onClick = {
                        write { repo.completeExercise(current, restSeconds); navigateAfterCompletion() }
                    }, enabled = sets.any { !it.done }) { Text(gymString(R.string.complete_all)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = previous, enabled = allItems.firstOrNull()?.id != current) { Text(gymString(R.string.previous_exercise)) }
                    TextButton(onClick = { advance(false) }) {
                        Text(if (allItems.lastOrNull()?.id == current) gymString(R.string.return_to_exercise_list) else gymString(R.string.entry_next_exercise))
                    }
                }
                if (options["showStats"] != "false" && isLive && fieldId == null) {
                    HorizontalDivider()
                    Text(gymString(R.string.current_record), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf("1RM 최대" to displayWeight(maxRep, unit), "최대 중량" to displayWeight(maxWeight, unit),
                            "총 볼륨" to displayWeight(volume.toLong(), unit), "총 횟수" to done.sumOf { it.reps ?: 0 }.toString()
                        ).forEach { (label, number) ->
                            Column(Modifier.weight(1f).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(number.ifBlank { "—" }, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                Text(label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (showRecent && fieldId == null) {
                    HorizontalDivider()
                    Text(gymString(R.string.show_recent_exercise), Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.titleSmall)
                    if (recent.isEmpty()) Text(gymString(R.string.no_recent_exercise), style = MaterialTheme.typography.bodySmall)
                    recent.forEach { record ->
                        val weight = record.weightMg?.let { "${displayWeight(it, unit)} $unit" }
                        Text(listOfNotNull(record.date, record.gym, weight,
                            gymString(R.string.completed_set_rep_count, record.sets, record.reps)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        SnackbarHost(snackbar)
        val step = options["stepMg:${item.exerciseId}"]?.toLongOrNull()
        if (field != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { directInput = true }) { Text(gymString(R.string.direct_entry)) }
            }
            WorkoutKeypad(
                fieldWeight, options, keyAmounts(options, fieldWeight, displayWeight(step, unit).toDoubleOrNull()),
                digit = { character -> update(if (selectAll) character else input + character) },
                erase = { update(if (selectAll) "" else input.dropLast(1)) },
                increment = { amount ->
                    val currentValue = input.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO
                    update((currentValue + amount.toBigDecimal()).max(java.math.BigDecimal.ZERO).stripTrailingZeros().toPlainString())
                },
                move = ::moveField, confirm = {
                    if (!validSetNumber(input, fieldWeight, final = true)) error = invalidNumberLabel else closeKeyboard()
                }
            )
        } else {
            if (workout.status == "ACTIVE" && sets.firstOrNull { !it.done }?.let { it.startedAt == null } == true) {
                TextButton(onClick = { write { repo.markNextSetStarted(workout.id, item.id) } }) { Text(gymString(R.string.next_set_start)) }
            }
            if (restMs != null && (!overtime || options["timerOvertime"] != "false")) {
                RestControls(workout, restMs, restStep, { expandedTimer = true }) { operation, amount ->
                    write { edits.timer(workout.id, operation, amount, boot) }
                }
            }
        }
    }

    if (directInput && field != null) {
        DirectSetInput(input, fieldWeight, { directInput = false }) { value ->
            update(value)
            directInput = false
            closeKeyboard()
        }
    }

    if (showMenu) Options(item.displayName(), { showMenu = false }) {
        PickLine(gymString(R.string.entry_change_unit, unit), { unit = if (unit == "kg") "lb" else "kg"; fieldId = null; showMenu = false })
        PickLine(gymString(R.string.workout_note), { showMenu = false; noteOpen = true })
        if (showDemo) PickLine(gymString(R.string.exercise_visual), { showMenu = false; demoOpen = true })
        if (editable) PickLine(gymString(R.string.replace_exercise), {
            showMenu = false
            closeKeyboard()
            if (sets.any { it.done }) confirmReplacement = true else replace()
        })
        PickLine(gymString(R.string.rest_by_exercise), { showMenu = false; detailSet = item.id to "exerciseRest" })
        PickLine(gymString(R.string.rep_and_step_targets), { showMenu = false; configureTarget = true })
        if (options["showPlates"] != "false" && workout.gymId != null && item.equipment == "바벨") {
            PickLine(gymString(R.string.plate_setup), { showMenu = false; showPlates = true })
        }
        PickLine(gymString(R.string.add_exercise), { showMenu = false; add() })
        if (isLive) PickLine(if (workout.status == "PAUSED") "재개" else "일시정지", {
            fieldId = null
            showMenu = false
            write { if (workout.status == "PAUSED") repo.resume(workout.id) else repo.pause(workout.id) }
        })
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
        Options("${row.position + 1} 세트", { setMenu = null }) {
            listOf(gymString(R.string.set_type_label) to "type", gymString(R.string.grip_type_label) to "grip",
                (if (options["useRir"] == "true") "RIR" else "RPE") to "rpe", gymString(R.string.set_rest_setting) to "rest")
                .forEach { (label, mode) -> PickLine(label, { setMenu = null; detailSet = row.id to mode }) }
            PickLine(gymString(R.string.delete_set), { setMenu = null; deleteSet = row })
            PickLine(gymString(R.string.copy_previous_set), { setMenu = null; write { edits.addSet(item.id, row.id) } })
        }
    }
    deleteSet?.let { row ->
        Confirm(gymString(R.string.delete_set), "이 세트의 입력값을 삭제하시겠습니까?", { deleteSet = null }, {
            deleteSet = null
            remove(row)
        }, "삭제")
    }
    if (expandedTimer && restMs != null) AlertDialog(
        onDismissRequest = { expandedTimer = false }, title = { Text(gymString(R.string.rest_time)) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { (restMs.coerceAtLeast(0) / (restSeconds.coerceAtLeast(1) * 1_000f)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxSize(), strokeWidth = 7.dp)
                    Text(restLabel(restMs), style = MaterialTheme.typography.headlineMedium)
                }
                RestControls(workout, restMs, restStep, null) { operation, amount -> write {
                    edits.timer(workout.id, operation, amount, boot)
                    if (operation == "stop") expandedTimer = false
                } }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    listOf(30, 60, 90, 120).forEach { seconds ->
                        TextButton(onClick = { write { edits.timer(workout.id, "set", seconds * 1_000L, boot) } }) {
                            Text(gymString(R.string.duration_seconds, seconds.toString()))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { expandedTimer = false }) { Text(gymString(R.string.minimize)) } }
    )
    if (error.isNotBlank()) AlertDialog(onDismissRequest = { error = "" }, text = { Text(error) },
        confirmButton = { TextButton(onClick = { error = "" }) { Text(gymString(R.string.confirm)) } })
    if (noteOpen) ExerciseNotes(repo.db, item.exerciseId, exerciseNotes, options["noteHelpClosed"] != "true") { noteOpen = false }
    bulkDialog?.let { (row, weight) ->
        Options(if (weight) "중량 변경 범위" else "횟수 변경 범위", { bulkDialog = null }) {
            listOf("one" to "현재 세트", "all" to "모든 미완료 세트", "next" to "현재 이후 미완료 세트")
                .forEach { (scope, label) -> PickLine(label, { bulkDialog = null; focus(row, weight, scope) }) }
        }
    }
    if (configureTarget) TrainingTarget(options, item.exerciseId, { configureTarget = false }) { lower, upper, step ->
        write {
            repo.db.withTransaction {
                repo.dao.save(Setting("overloadMin:${item.exerciseId}", lower.toString()))
                repo.dao.save(Setting("overloadMax:${item.exerciseId}", upper.toString()))
                repo.dao.save(Setting("stepMg:${item.exerciseId}", step.toString()))
            }
            configureTarget = false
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
    if (tips) AlertDialog(onDismissRequest = { tips = false }, title = { Text(gymString(R.string.logging_tips)) },
        text = { Text(gymString(R.string.logging_tip_instructions)) },
        confirmButton = { TextButton(onClick = { tips = false }) { Text(gymString(R.string.close)) } })
    detailSet?.let { (id, mode) ->
        val row = sets.find { it.id == id }
        if (mode == "exerciseRest") RestSetting("운동별 휴식 시간", item.restSeconds, { detailSet = null }) { value ->
            write { edits.changeExercise(item.id) { it.copy(restSeconds = value) }; detailSet = null }
        } else if (row != null) SetDetails(row, mode, options["useRir"] == "true", { detailSet = null }) { edit ->
            write { edits.changeSet(id, edit); detailSet = null }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SetCell(
    value: String, label: String, selected: Boolean, enabled: Boolean,
    click: () -> Unit, longClick: () -> Unit, modifier: Modifier
) {
    val empty = gymString(R.string.set_empty_description)
    Box(modifier.heightIn(min = 48.dp)
        .semantics {
            contentDescription = label
            stateDescription = value.ifEmpty { empty }
        }
        .combinedClickable(enabled = enabled, onLongClick = longClick, onLongClickLabel = gymString(R.string.set_entry_range), onClick = click),
        contentAlignment = Alignment.CenterStart) {
        Surface(color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth(.84f)) {
            Box(Modifier.heightIn(min = 27.dp), contentAlignment = Alignment.Center) {
                Text(value.ifEmpty { "—" }, color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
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

private fun restLabel(ms: Long): String {
    val seconds = if (ms > 0) (ms + 999) / 1000 else (-ms) / 1000
    return (if (ms < 0) "+" else "") + elapsed(seconds * 1_000)
}

@Composable
private fun RestControls(workout: Workout, remaining: Long, step: Int, expand: (() -> Unit)?, action: (String, Long) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        val gesture = if (expand == null) Modifier else Modifier.pointerInput(expand) {
            var distance = 0f
            detectVerticalDragGestures(
                onDragStart = { distance = 0f },
                onVerticalDrag = { change, delta -> change.consume(); distance += delta },
                onDragEnd = { if (distance < -24.dp.toPx()) expand() }
            )
        }
        Row(Modifier.fillMaxWidth().then(gesture).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (expand != null) TextButton(onClick = expand, modifier = Modifier.weight(1f)) { Text(gymString(R.string.entry_rest_progress, restLabel(remaining))) }
            TextButton(onClick = { action("adjust", -step * 1_000L) }) { Text("−$step") }
            TextButton(onClick = { action("adjust", step * 1_000L) }) { Text("+$step") }
            TextButton(onClick = { action(if (workout.timerEndsAt != null) "pause" else "resume", 0) },
                enabled = workout.status == "ACTIVE") { Text(if (workout.timerEndsAt != null) "Ⅱ" else "▶") }
            TextButton(onClick = { action("stop", 0) }) { Text("■") }
        }
    }
}
