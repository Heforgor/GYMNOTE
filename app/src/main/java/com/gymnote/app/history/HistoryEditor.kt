package com.gymnote.app.history

import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.popupBackground
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.gymnote.app.training.EntryAction
import com.gymnote.app.training.EntryMark
import com.gymnote.app.training.EntrySection
import com.gymnote.app.training.EntryLoggingTips
import com.gymnote.app.training.EntryPinnedNotes
import com.gymnote.app.training.EntrySetMenu
import com.gymnote.app.training.EntrySetSummary
import com.gymnote.app.training.AnimatedWorkoutKeypad
import com.gymnote.app.training.KeypadField
import com.gymnote.app.training.rememberKeypadViewport
import com.gymnote.app.training.ExerciseNotes
import com.gymnote.app.training.copySetForInsertion
import com.gymnote.app.training.ExerciseVisualPreview
import com.gymnote.app.training.rememberExerciseVisuals
import com.gymnote.app.training.RoutineNameDialog
import com.gymnote.app.training.SetCell
import com.gymnote.app.training.SetDoneCell
import com.gymnote.app.training.SmartTraining
import com.gymnote.app.training.WorkoutActionIcon
import com.gymnote.app.training.WorkoutEntryDesign
import com.gymnote.app.training.WorkoutKeypad
import com.gymnote.app.training.displayWeight
import com.gymnote.app.training.validSetNumber
import com.gymnote.app.training.weightMg
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.optionLabel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.training.ExercisePicker
import com.gymnote.app.training.Options
import com.gymnote.app.training.PickLine
import com.gymnote.app.training.SetDetails
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.launch

@Composable
private fun HistoryTimeValue(
    value: String, label: String, icon: CompletionGlyph?, enabled: Boolean,
    modifier: Modifier, change: () -> Unit,
) {
    val d = WorkoutEntryDesign
    Row(modifier.heightIn(min = 48.dp).clickable(enabled = enabled, onClickLabel = label, onClick = change)
        .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        icon?.let { CompletionIcon(it, d.muted, Modifier.size(17.dp)) }
        Text(value, color = d.text, style = MaterialTheme.typography.bodyMedium)
    }
}

private data class HistoryField(val exercise: String, val set: String, val weight: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryEditor(db: GymDatabase, id: String?, date: String, unit: String, onBack: () -> Unit, onSaved: (String, String) -> Unit) {
    var initial by remember { mutableStateOf<HistoryDraft?>(null) }
    var draft by remember { mutableStateOf<HistoryDraft?>(null) }
    var editingSet by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var replace by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmSave by remember { mutableStateOf(false) }
    var completeAll by remember { mutableStateOf(true) }
    var adding by remember { mutableStateOf(false) }
    val finish = gymString(if (id == null) R.string.history_finish_create else R.string.history_finish_edit)
    val scope = rememberCoroutineScope()
    val d = WorkoutEntryDesign
    val setGap = 8.dp
    val indexWeight = 42f
    val doneWeight = 48f
    val fontScale = 1.10f
    val options = LocalOptions.current
    val rir = options["useRir"] == "true"
    val invalidNumber = gymString(R.string.entry_number_required)
    val defaultRest = options["restSeconds"]?.toIntOrNull()?.coerceIn(0, 600) ?: 60
    val training = remember(db) { SmartTraining(db) }
    var field by remember { mutableStateOf<HistoryField?>(null) }
    var selectAll by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<ExerciseInput?>(null) }
    var help by remember { mutableStateOf(false) }
    var noteExercise by remember { mutableStateOf<ExerciseInput?>(null) }
    var editingTime by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(id) {
        try {
            val data = editDraft(id?.let { loadLog(db, it) }, unit, date)
            initial = data
            draft = data
        } catch (e: Exception) {
            problem = e.userMessage()
        }
    }
    fun back() {
        if (saving) return
        when {
            confirmSave -> confirmSave = false
            picker -> picker = false
            field != null -> field = null
            draft != initial -> discard = true
            else -> onBack()
        }
    }
    val latestBack by rememberUpdatedState(::back)
    val value = draft
    val keypadField = field?.let { KeypadField(it.set, it.weight) }
    val keypadIndex = value?.exercises?.indexOfFirst { it.row.id == field?.exercise } ?: -1
    val keypadViewport = rememberKeypadViewport(listState, keypadField, keypadIndex + 1)
    fun requestSave() {
        if (saving || draft == null) return
        completeAll = true
        confirmSave = true
    }
    fun save() {
        val current = draft ?: return
        if (saving || !confirmSave) return
        val markComplete = completeAll
        saving = true
        confirmSave = false
        field = null
        scope.launch {
            try {
                val saved = if (markComplete) current.withValidSetsCompleted() else current
                onSaved(saveHistory(db, saved), saved.date)
            } catch (e: Exception) { problem = e.userMessage() }
            finally { saving = false }
        }
    }
    fun replaceItem(item: ExerciseInput) {
        draft = draft?.let { current ->
            current.copy(exercises = current.exercises.map { if (it.row.id == item.row.id) item else it })
        }
    }
    fun changeField(change: (String) -> String) {
        val target = field ?: return
        val item = draft?.exercises?.find { it.row.id == target.exercise } ?: return
        val set = item.sets.find { it.row.id == target.set } ?: return
        val current = if (target.weight) set.weight else set.reps
        val next = change(if (selectAll) "" else current)
        if (!validSetNumber(next, target.weight)) return
        selectAll = false
        replaceItem(item.copy(sets = item.sets.map {
            if (it != set) it else if (target.weight) it.copy(weight = next) else it.copy(reps = next)
        }))
    }
    val panel: @Composable () -> Unit = {
        if (picker) {
            BackHandler { picker = false }
            ExercisePicker(db, onBack = { picker = false }, single = replace != null, onAdd = { ids ->
                if (!adding) {
                    adding = true
                    val replaceId = replace
                    scope.launch {
                        try {
                            var working = requireNotNull(draft)
                            for (exerciseId in ids) {
                                val exercise = requireNotNull(db.dao().exercise(exerciseId)?.takeIf { it.deletedAt == null })
                                val recent = if (replaceId == null) {
                                    training.recentSetGroups(exercise.id, exercise.weightMode, includeIncomplete = true)
                                        .firstOrNull { it.date <= working.date && it.workoutId != id }?.sets.orEmpty()
                                } else emptyList()
                                working = working.add(exercise, replaceId, recent)
                            }
                            if (picker) {
                                draft = working
                                picker = false
                            }
                        } catch (e: Exception) { problem = e.userMessage() }
                        finally { adding = false }
                    }
                }
            })
        } else Column(Modifier.fillMaxSize().background(d.background)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(value?.row?.title ?: gymString(R.string.history_edit_workout), Modifier.weight(1f, fill = false),
                        fontSize = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val renameLabel = gymString(R.string.rename)
                    IconButton(onClick = { naming = true }, enabled = value != null && !saving) {
                        EntryMark("pencil", d.muted, Modifier.size(21.dp).semantics { contentDescription = renameLabel })
                    }
                }
                Button(onClick = ::requestSave, enabled = value != null && !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = d.accent, contentColor = Color.Black)) {
                    Text(finish)
                }
            }
            if (value == null) {
                if (problem == null) CircularProgressIndicator(Modifier.padding(16.dp))
            } else {
                LazyColumn(Modifier.weight(1f).then(keypadViewport.measure()), state = listState, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            HistoryTimeValue(value.date, gymString(R.string.date), CompletionGlyph.Calendar,
                                !saving, Modifier.weight(1.5f)) { editingTime = "date" }
                            HistoryTimeValue(value.time.ifBlank { "—" }, "HH:mm", CompletionGlyph.Clock,
                                !saving, Modifier.weight(1f)) { editingTime = "time" }
                            HistoryTimeValue("${value.minutes} ${gymString(R.string.minutes)}", gymString(R.string.minutes),
                                null, !saving, Modifier.weight(.85f)) { editingTime = "duration" }
                        }
                        RatingRow(value.row.rating, !saving, compact = true) { draft = value.copy(row = value.row.copy(rating = it)) }
                        OutlinedTextField(value.row.memo, { memo -> draft = value.copy(row = value.row.copy(memo = memo)) },
                            Modifier.fillMaxWidth(), placeholder = { CompletionMemoHint() }, minLines = 1, maxLines = 5,
                            shape = RoundedCornerShape(12.dp), enabled = !saving)
                    }
                    items(value.exercises, key = { it.row.id }) { item ->
                        val index = value.exercises.indexOf(item)
                        val movement = item.row.displayName()
                        val removeLabel = gymString(R.string.remove)
                        val infoLabel = gymString(R.string.details)
                        var notesOpen by rememberSaveable { mutableStateOf(false) }
                        var recordsOpen by rememberSaveable { mutableStateOf(false) }
                        val notesFlow = remember(item.row.exerciseId) { db.dao().exerciseNotes(item.row.exerciseId) }
                        val notes by notesFlow.collectAsStateWithLifecycle(emptyList())
                        val effectiveRest = item.row.restSeconds ?: defaultRest
                        val original = value.base?.row
                        var prior by remember(db, item.row.exerciseId, item.row.weightMode, original) {
                            mutableStateOf<com.gymnote.app.training.RecentSetGroup?>(null)
                        }
                        LaunchedEffect(db, item.row.exerciseId, item.row.weightMode, original) {
                            prior = training.recentSetGroups(item.row).firstOrNull {
                                it.workoutId != original?.id && (original == null || it.date < original.date ||
                                    it.date == original.date && it.completedAt < (original.endedAt ?: original.createdAt))
                            }
                        }
                        fun updateSets(sets: List<SetInput>) {
                            if (field?.exercise == item.row.id && sets.none { it.row.id == field?.set }) field = null
                            replaceItem(item.copy(sets = sets))
                        }
                        Column(Modifier.fillMaxWidth().animateItem(placementSpec = tween(GymMotion.sets))
                            .animateContentSize(tween(GymMotion.sets)),
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            HorizontalDivider(color = d.cell)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                val nameStyle = MaterialTheme.typography.titleMedium
                                Text("${index + 1}. $movement", Modifier.weight(1f),
                                    style = nameStyle.copy(fontSize = nameStyle.fontSize * 1.125f * fontScale))
                                IconButton(enabled = !saving, onClick = {
                                    if (field?.exercise == item.row.id) field = null
                                    draft = draft?.let { it.copy(exercises = it.exercises.filterNot { exercise -> exercise.row.id == item.row.id }) }
                                }) {
                                    WorkoutActionIcon("delete", d.muted, Modifier.size(21.dp)
                                        .semantics { contentDescription = removeLabel })
                                }
                                IconButton(onClick = { info = item }) { EntryMark("info", d.muted, Modifier.size(21.dp)
                                    .semantics { contentDescription = infoLabel }) }
                            }
                            val volume = item.sets.filter { it.row.done }.sumOf {
                                (weightMg(it.weight, it.unit) ?: 0L).toDouble() * (it.reps.toIntOrNull() ?: 0)
                            }
                            val previous = prior?.sets?.sumOf { (it.weightMg ?: 0L).toDouble() * (it.reps ?: 0) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                val size = LocalTextStyle.current.fontSize * fontScale
                                Text(gymString(R.string.entry_volume_label), color = d.yellow, fontSize = size)
                                Text("${displayWeight(volume.toLong(), unit)} $unit", color = d.text, fontSize = size)
                                previous?.let { Text("${displayWeight(it.toLong(), unit)} $unit", color = d.muted, fontSize = size) }
                            }
                            EntrySection(gymString(R.string.workout_note), notesOpen, { notesOpen = !notesOpen },
                                "▤", gymString(R.string.show_notes), fontScale) { noteExercise = item }
                            AnimatedVisibility(notesOpen, enter = expandVertically(tween(GymMotion.expand)) + fadeIn(),
                                exit = shrinkVertically(tween(GymMotion.expand)) + fadeOut()) {
                                Column { EntryPinnedNotes(notes) }
                            }
                            EntrySection(gymString(R.string.entry_set_details), recordsOpen, { recordsOpen = !recordsOpen },
                                "?", gymString(R.string.logging_tips), fontScale) { help = true }
                            Row(horizontalArrangement = Arrangement.spacedBy(setGap)) {
                                listOf(gymString(R.string.set) to indexWeight, unit.uppercase() to d.inputWeight,
                                    gymString(R.string.reps_short) to d.inputWeight, gymString(R.string.done) to doneWeight).forEach { (label, weight) ->
                                    Box(Modifier.weight(weight), contentAlignment = Alignment.Center) {
                                        val labelStyle = MaterialTheme.typography.labelMedium
                                        Text(label, color = d.muted, style = labelStyle,
                                            fontSize = labelStyle.fontSize * 1.15f)
                                    }
                                }
                                Spacer(Modifier.width(d.menuWidth))
                            }
                            item.sets.forEachIndexed { n, set -> key(set.row.id) {
                                val load = HistoryField(item.row.id, set.row.id, true)
                                val reps = load.copy(weight = false)
                                fun focus(next: HistoryField) { field = next; selectAll = true }
                                Column(Modifier.fillMaxWidth().background(d.background),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(setGap)) {
                                        SetCell(if (set.row.type == "일반") (n + 1).toString() else optionLabel(set.row.type),
                                            gymString(R.string.set), false, !saving,
                                            { editingSet = Triple(item.row.id, set.row.id, "type") }, null, Modifier.weight(indexWeight), fontSize = d.cellText * fontScale)
                                        SetCell(set.weight, gymString(R.string.set_weight_description, n + 1, unit), field == load,
                                            !saving, { focus(load) }, null, Modifier.weight(d.inputWeight).then(
                                            if (field == load) keypadViewport.measureField(KeypadField(set.row.id, true)) else Modifier),
                                        fontSize = d.cellText * fontScale)
                                        SetCell(set.reps, gymString(R.string.set_reps_description, n + 1), field == reps,
                                            !saving, { focus(reps) }, null, Modifier.weight(d.inputWeight).then(
                                            if (field == reps) keypadViewport.measureField(KeypadField(set.row.id, false)) else Modifier),
                                        fontSize = d.cellText * fontScale)
                                        SetDoneCell(set.row.done, !saving, gymString(R.string.set_done_description, n + 1),
                                            Modifier.weight(doneWeight)) {
                                            updateSets(item.sets.map { if (it != set) it else it.copy(row = it.row.copy(done = !it.row.done)) })
                                        }
                                        val menuLabel = gymString(R.string.set_menu_description, n + 1)
                                        IconButton(onClick = { editingSet = Triple(item.row.id, set.row.id, "menu") },
                                            modifier = Modifier.width(d.menuWidth).height(44.dp), enabled = !saving) {
                                            EntryMark("more", d.muted, Modifier.size(d.setMenuIcon)
                                                .semantics { contentDescription = menuLabel })
                                        }
                                    }
                                    AnimatedVisibility(recordsOpen, enter = expandVertically(tween(GymMotion.expand)) + fadeIn(),
                                        exit = shrinkVertically(tween(GymMotion.expand)) + fadeOut()) {
                                        Column {
                                            EntrySetSummary(set.row, effectiveRest, !saving,
                                                edit = { mode -> editingSet = Triple(item.row.id, set.row.id, mode) },
                                                showTypeAndRpe = true, rir = rir)
                                        }
                                    }
                                }
                            } }
                            Row(Modifier.fillMaxWidth()) {
                                EntryAction(gymString(R.string.more_sets).trimStart('＋', '+', ' '), "plus", d.accent, !saving, {
                                    updateSets(item.sets + newSet(item.row.id, unit, item.sets.lastOrNull(), item.sets.size))
                                }, Modifier.weight(1f), fontSize = d.actionText * fontScale)
                                EntryAction(gymString(R.string.history_remove_set), "minus", d.yellow, !saving && item.sets.isNotEmpty(), {
                                    if (field?.set == item.sets.last().row.id) field = null
                                    updateSets(item.sets.dropLast(1))
                                }, Modifier.weight(1f), fontSize = d.actionText * fontScale)
                            }
                        }
                    }
                }
                var keypadTarget by remember { mutableStateOf<HistoryField?>(null) }
                val target = field ?: keypadTarget
                SideEffect { field?.let { keypadTarget = it } }
                AnimatedWorkoutKeypad(keypadViewport) {
                    if (target != null) {
                        val fields = value.exercises.flatMap { exercise -> exercise.sets.flatMap { set ->
                            listOf(HistoryField(exercise.row.id, set.row.id, true), HistoryField(exercise.row.id, set.row.id, false))
                        } }
                        fun move(shift: Int, closeAtEnd: Boolean = false) {
                            val next = fields.getOrNull(fields.indexOf(target) + shift)
                            if (next != null) { field = next; selectAll = true }
                            else if (closeAtEnd) field = null
                        }
                        WorkoutKeypad(target.weight, options,
                            digit = { digit -> changeField { it + digit } },
                            erase = { changeField { it.dropLast(1) } },
                            increment = { delta -> changeField {
                                ((it.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) + delta.toBigDecimal())
                                    .max(java.math.BigDecimal.ZERO).stripTrailingZeros().toPlainString()
                            } },
                            move = { move(it) }, confirm = {
                                val set = draft?.exercises?.firstOrNull { it.row.id == target.exercise }
                                    ?.sets?.firstOrNull { it.row.id == target.set }
                                val raw = if (target.weight) set?.weight else set?.reps
                                if (validSetNumber(raw.orEmpty(), target.weight, final = true)) move(1, closeAtEnd = true)
                                else problem = invalidNumber
                            })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    EntryAction(gymString(R.string.add_exercises).removePrefix("＋ "), "plus", Color(0xFF32C979), !saving && !adding, {
                        field = null
                        replace = null
                        picker = true
                    }, Modifier.weight(1f), fontSize = d.actionText * fontScale)
                    TextButton(onClick = ::requestSave, enabled = !saving, modifier = Modifier.weight(1f)) {
                        WorkoutActionIcon("flag", d.accent, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(finish, color = d.accent)
                    }
                }
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = latestBack,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { target ->
                if (target != SheetValue.Hidden) true
                else when {
                    saving || confirmSave -> false
                    picker -> { picker = false; false }
                    field != null -> { field = null; false }
                    draft != initial -> { discard = true; false }
                    else -> true
                }
            }),
        containerColor = d.background, contentColor = d.text,
        dragHandle = { BottomSheetDefaults.DragHandle(color = d.accent) },
    ) {
        BackHandler(onBack = latestBack)
        Box(Modifier.fillMaxWidth().fillMaxHeight(.93f).imePadding()) { panel() }
    }
    if (naming && value != null) RoutineNameDialog(value.row.title, { naming = false }) { title ->
        draft = draft?.let { it.copy(row = it.row.copy(title = title)) }
        naming = false
    }
    info?.let { item ->
        val visuals = rememberExerciseVisuals()
        Options(item.row.displayName(), { info = null }) {
            ExerciseVisualPreview(visuals[item.row.exerciseId], item.row.exerciseId, item.row.displayName())
            Text(listOf(item.row.primaryMuscle, item.row.secondaryMuscle, item.row.equipment)
                .filter(String::isNotBlank).joinToString(" · "), Modifier.padding(16.dp))
            PickLine(gymString(R.string.replace), { replace = item.row.id; info = null; picker = true })
        }
    }
    if (help) EntryLoggingTips { help = false }
    noteExercise?.let { item ->
        val notes by remember(item.row.exerciseId) { db.dao().exerciseNotes(item.row.exerciseId) }
            .collectAsStateWithLifecycle(emptyList())
        ExerciseNotes(db, item.row.exerciseId, item.row.displayName(), notes, options["noteHelpClosed"] != "true") {
            noteExercise = null
        }
    }
    editingTime?.let { kind ->
        if (value != null) {
            val title = when (kind) {
                "date" -> gymString(R.string.date)
                "time" -> "HH:mm"
                else -> gymString(R.string.minutes)
            }
            val original = when (kind) {
                "date" -> value.date
                "time" -> value.time
                else -> value.minutes
            }
            var next by remember(kind) { mutableStateOf(original) }
            AlertDialog(onDismissRequest = { editingTime = null }, title = { Text(title) },
                text = {
                    OutlinedTextField(next, { next = it }, Modifier.fillMaxWidth(), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = if (kind == "duration") KeyboardType.Number else KeyboardType.Text))
                },
                dismissButton = { TextButton(onClick = { editingTime = null }) { Text(gymString(R.string.cancel)) } },
                confirmButton = { TextButton(onClick = {
                    draft = when (kind) {
                        "date" -> value.copy(date = next.trim())
                        "time" -> value.copy(time = next.trim())
                        else -> value.copy(minutes = next.trim())
                    }
                    editingTime = null
                }) { Text(gymString(R.string.confirm)) } })
        }
    }
    editingSet?.let { (itemId, rowId, mode) ->
        val item = draft?.exercises?.firstOrNull { it.row.id == itemId }
        val row = item?.sets?.firstOrNull { it.row.id == rowId }
        if (item != null && row != null && value != null) {
            fun update(sets: List<SetInput>) {
                if (field?.set == rowId && sets.none { it.row.id == rowId }) field = null
                replaceItem(item.copy(sets = sets))
                editingSet = null
            }
            val effectiveRest = item.row.restSeconds ?: defaultRest
            if (mode == "menu") {
                val index = item.sets.indexOf(row)
                EntrySetMenu(item.row.displayName(), row.row, index + 1, row.weight, row.reps, row.unit,
                    rir, effectiveRest, close = { editingSet = null },
                    edit = { editingSet = Triple(itemId, rowId, it) },
                    remove = { update(item.sets.filterNot { it.row.id == rowId }) },
                    insertBefore = {
                        val inserted = row.copy(row = copySetForInsertion(row.row, index))
                        update(item.sets.toMutableList().apply { add(index, inserted) })
                    })
            } else SetDetails(
                row.row, mode, rir, effectiveRest, close = { editingSet = null },
            ) { edit ->
                update(item.sets.map { if (it.row.id == rowId) it.copy(row = edit(it.row)) else it })
            }
        }
    }
    if (confirmSave) AlertDialog(
        onDismissRequest = { confirmSave = false },
        icon = { EntryMark("pencil", d.yellow, Modifier.size(24.dp)) },
        title = { Text(finish) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(gymString(R.string.history_confirm_save))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val label = gymString(R.string.history_complete_all_sets)
                    Text(label, Modifier.weight(1f))
                    Switch(checked = completeAll, onCheckedChange = { completeAll = it },
                        modifier = Modifier.semantics { contentDescription = label },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = d.accent))
                }
            }
        },
        dismissButton = { TextButton(onClick = { confirmSave = false }) { Text(gymString(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = ::save) { Text(gymString(R.string.confirm), color = d.accent) } },
        containerColor = popupBackground(d.background), titleContentColor = d.text, textContentColor = d.text,
        shape = RoundedCornerShape(d.cellCorner),
    )
    if (discard) HistoryConfirm("변경 취소", "저장하지 않은 편집을 폐기할까요?", "폐기", { discard = false }, onBack)
    HistoryError(problem) { problem = null }
}
