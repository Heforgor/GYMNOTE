package com.gymnote.app.history

import com.gymnote.app.ui.displayName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
internal fun HistoryEditor(db: GymDatabase, id: String?, date: String, unit: String, onBack: () -> Unit, onSaved: (String) -> Unit) {
    var initial by remember { mutableStateOf<HistoryDraft?>(null) }
    var draft by remember { mutableStateOf<HistoryDraft?>(null) }
    var editingSet by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var replace by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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
        if (draft != initial) discard = true else onBack()
    }
    BackHandler { if (picker) picker = false else back() }
    val value = draft
    if (picker) {
        ExercisePicker(db, onBack = { picker = false }, single = replace != null, onAdd = { ids ->
            scope.launch {
                try {
                    var working = requireNotNull(draft)
                    for (exerciseId in ids) {
                        val exercise = requireNotNull(db.dao().exercise(exerciseId)?.takeIf { it.deletedAt == null })
                        working = working.add(exercise, replace)
                    }
                    draft = working
                    picker = false
                } catch (e: Exception) {
                    problem = e.userMessage()
                }
            }
        })
    } else Column(Modifier.fillMaxSize()) {
        HistoryHeader(if (id == null) "과거 기록 추가" else "기록 수정", ::back) {
            TextButton(enabled = value != null && !saving, onClick = {
                if (saving) return@TextButton
                saving = true
                scope.launch {
                    try { onSaved(saveHistory(db, requireNotNull(draft))) }
                    catch (e: Exception) { problem = e.userMessage() }
                    finally { saving = false }
                }
            }) { Text(if (saving) "저장 중" else "저장") }
        }
        if (value == null) {
            if (problem == null) CircularProgressIndicator(Modifier.padding(16.dp))
        } else {
            fun replaceItem(item: ExerciseInput) {
                draft = draft?.let { current ->
                    current.copy(exercises = current.exercises.map { if (it.row.id == item.row.id) item else it })
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(value.row.title, { title -> draft = value.copy(row = value.row.copy(title = title)) },
                        Modifier.fillMaxWidth(), label = { Text(gymString(R.string.workout_name)) }, singleLine = true, enabled = !saving)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        OutlinedTextField(value.date, { draft = value.copy(date = it) }, Modifier.weight(1.3f),
                            label = { Text(gymString(R.string.date)) }, singleLine = true, enabled = !saving)
                        OutlinedTextField(value.time, { draft = value.copy(time = it) }, Modifier.weight(1f),
                            label = { Text("HH:mm") }, singleLine = true, enabled = !saving)
                        OutlinedTextField(value.minutes, { draft = value.copy(minutes = it) }, Modifier.weight(1f),
                            label = { Text(gymString(R.string.minutes)) }, singleLine = true, enabled = !saving,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                    RatingRow(value.row.rating, !saving) { draft = value.copy(row = value.row.copy(rating = it)) }
                    OutlinedTextField(value.row.memo, { memo -> draft = value.copy(row = value.row.copy(memo = memo)) },
                        Modifier.fillMaxWidth(), label = { Text(gymString(R.string.workout_note)) }, maxLines = 4, enabled = !saving)
                }
                items(value.exercises, key = { it.row.id }) { item ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        HorizontalDivider()
                        var menu by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.row.displayName(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { menu = true }, enabled = !saving) { Text("•••") }
                        }
                        if (menu) Options(item.row.displayName(), { menu = false }) {
                            PickLine(gymString(R.string.replace), { menu = false; replace = item.row.id; picker = true })
                            PickLine(gymString(R.string.remove), {
                                menu = false
                                draft = value.copy(exercises = value.exercises.filterNot { it.row.id == item.row.id })
                            })
                        }
                        fun updateSet(id: String, transform: (SetInput) -> SetInput) {
                            replaceItem(item.copy(sets = item.sets.map { if (it.row.id == id) transform(it) else it }))
                        }
                        item.sets.forEachIndexed { index, set ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { editingSet = Triple(item.row.id, set.row.id, "type") },
                                    modifier = Modifier.width(48.dp), enabled = !saving, contentPadding = PaddingValues(0.dp)) {
                                    Text(if (set.row.type == "일반") "${index + 1}" else set.row.type, maxLines = 1)
                                }
                                OutlinedTextField(set.weight, { next -> updateSet(set.row.id) { it.copy(weight = next) } },
                                    Modifier.weight(1f), label = { Text(unit) }, singleLine = true, enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                                OutlinedTextField(set.reps, { next -> updateSet(set.row.id) { it.copy(reps = next) } },
                                    Modifier.weight(1f), label = { Text(gymString(R.string.reps_short)) }, singleLine = true, enabled = !saving,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                                Checkbox(set.row.done, { done -> updateSet(set.row.id) { it.copy(row = it.row.copy(done = done)) } },
                                    enabled = !saving)
                                TextButton(onClick = { editingSet = Triple(item.row.id, set.row.id, "menu") },
                                    modifier = Modifier.width(48.dp), enabled = !saving, contentPadding = PaddingValues(0.dp)) { Text("•••") }
                            }
                        }
                        TextButton(onClick = { replaceItem(item.copy(sets = item.sets + newSet(item.row.id, unit))) },
                            enabled = !saving) { Text(gymString(R.string.more_sets)) }
                    }
                }
                item { TextButton(onClick = { replace = null; picker = true }, enabled = !saving) { Text(gymString(R.string.add_exercises)) } }
            }
        }
    }
    editingSet?.let { (itemId, rowId, mode) ->
        val item = draft?.exercises?.firstOrNull { it.row.id == itemId }
        val row = item?.sets?.firstOrNull { it.row.id == rowId }
        if (item != null && row != null && value != null) {
            fun update(sets: List<SetInput>) {
                draft = value.copy(exercises = value.exercises.map {
                    if (it.row.id == itemId) it.copy(sets = sets) else it
                })
                editingSet = null
            }
            if (mode == "menu") Options(gymString(R.string.edit_set), { editingSet = null }) {
                listOf("세트 타입" to "type", "그립 타입" to "grip", "RPE" to "rpe", "목표 휴식" to "rest")
                    .forEach { (label, option) ->
                        PickLine(label, { editingSet = Triple(itemId, rowId, option) })
                    }
                PickLine(gymString(R.string.delete), { update(item.sets.filterNot { it.row.id == rowId }) })
            } else SetDetails(
                row.row,
                mode,
                rir = false,
                effectiveRest = item.row.restSeconds
                    ?: LocalOptions.current["restSeconds"]?.toIntOrNull()?.coerceIn(0, 600)
                    ?: 60,
                close = { editingSet = null },
            ) { edit ->
                update(item.sets.map { if (it.row.id == rowId) it.copy(row = edit(it.row)) else it })
            }
        }
    }
    if (discard) HistoryConfirm("변경 취소", "저장하지 않은 편집을 폐기할까요?", "폐기", { discard = false }, onBack)
    HistoryError(problem) { problem = null }
}
