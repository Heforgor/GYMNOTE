package com.gymnote.app.training

import com.gymnote.app.ui.exerciseName
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun CatalogScreen(db: GymDatabase, onBack: () -> Unit) = ExercisePicker(db, onBack)

@Composable fun ExercisePicker(db: GymDatabase, onBack: () -> Unit, single: Boolean = false, onAdd: ((List<String>) -> Unit)? = null) {
    val dao = db.dao()
    val all by remember(db) { dao.exercises() }.collectAsState(emptyList())
    val history by remember(db) { dao.workouts() }.collectAsState(emptyList())
    val instances by remember(db) { dao.instances() }.collectAsState(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val write = rememberWrite()
    val scroll = rememberLazyListState()
    var selected by rememberSaveable(stateSaver = listSaver<List<String>, String>(
        save = { it }, restore = { it.toList() }
    )) { mutableStateOf(emptyList<String>()) }
    var tab by rememberSaveable { mutableStateOf("전체") }
    var muscle by rememberSaveable { mutableStateOf("") }
    var equipment by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Exercise?>(null) }
    var editing by remember { mutableStateOf<Exercise?>(null) }
    var confirmDelete by remember { mutableStateOf<Exercise?>(null) }
    var seedError by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val language = LocalOptions.current["language"]
    val duplicates = LocalOptions.current["duplicates"] != "false"
    LaunchedEffect(db, retry) {
        try {
            dao.seedCatalog(Catalog.entries)
            seedError = false
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            seedError = true
        }
    }
    val catalog = remember(all) { all.filter { it.deletedAt == null } }
    val usage = remember(history, instances, sets) {
        val dates = history.filter { it.status == "FINISHED" && it.deletedAt == null }.associate { it.id to (it.endedAt ?: it.createdAt) }
        val completed = sets.filter { it.done }.map { it.instanceId }.toHashSet()
        instances.filter { it.workoutId in dates && it.id in completed }.distinctBy { it.exerciseId to it.workoutId }.groupBy { it.exerciseId }
            .mapValues { (_, rows) -> rows.size to rows.maxOf { dates.getValue(it.workoutId) } }
    }
    if (editing != null) {
        val original = editing!!
        CustomExerciseEditor(original, catalog, { editing = null }) { exercise ->
            write { dao.save(exercise.copy(updatedAt = System.currentTimeMillis())); editing = null }
        }
        return
    }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(gymString(R.string.back)) }
            OutlinedTextField(query, { query = it }, Modifier.weight(1f).testTag("exercise-query"),
                placeholder = { Text(gymString(R.string.exercise_search)) }, singleLine = true)
        }
        ChoiceStrip(listOf("전체", "좋아하는", "자주하는", "최근", "커스텀"), tab) { tab = it }
        ChoiceStrip(listOf("모든 근육") + catalog.flatMap { muscles(it.primaryMuscle) + muscles(it.secondaryMuscle) }.distinct().sorted(), muscle.ifEmpty { "모든 근육" }) { muscle = if (it == "모든 근육") "" else it }
        ChoiceStrip(listOf("모든 장비") + catalog.map { it.equipment }.filter { it.isNotBlank() }.distinct().sorted(), equipment.ifEmpty { "모든 장비" }) { equipment = if (it == "모든 장비") "" else it }
        val matches = remember(catalog, query, tab, equipment, muscle, usage, language) {
            val rows = catalog.filter { row ->
                (equipment.isEmpty() || equipment == row.equipment) &&
                    (muscle.isEmpty() || muscle in muscles(row.primaryMuscle) || muscle in muscles(row.secondaryMuscle)) &&
                    Catalog.matches(row, query) &&
                    when (tab) { "좋아하는" -> row.favorite; "커스텀" -> row.custom; "최근", "자주하는" -> row.id in usage; else -> true }
            }
            when (tab) { "자주하는" -> rows.sortedByDescending { usage[it.id]?.first }; "최근" -> rows.sortedByDescending { usage[it.id]?.second }; else -> rows.sortedBy { exerciseName(it.nameKo, it.nameEn, language) } }
        }
        if (seedError) TextButton(onClick = { retry++ }) { Text(gymString(R.string.retry_catalog)) }
        TextButton(onClick = { editing = Exercise(nameKo = "", custom = true) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text(gymString(R.string.add_custom_exercise)) }
        LazyColumn(Modifier.weight(1f), state = scroll) {
            if (matches.isEmpty()) item { Text(gymString(R.string.no_matching_exercises), Modifier.padding(16.dp)) }
            items(matches, key = { it.id }) { row ->
                val n = selected.count { it == row.id }
                Row(Modifier.fillMaxWidth().clickable {
                    if (onAdd == null) menu = row
                    else if (single) onAdd(listOf(row.id))
                    else selected = if (n == 0) selected + row.id else selected.filterNot { it == row.id }
                }.padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(if (n > 0) "✓$n" else displayMuscles(row.primaryMuscle).take(2).ifEmpty { "G" }, n > 0)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(row.displayName(), fontWeight = FontWeight.SemiBold)
                        Text(listOf(displayMuscles(row.primaryMuscle), optionLabel(row.equipment)).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp)
                    }
                    TextButton(onClick = { menu = row }) { Text("•••") }
                }
            }
        }
        if (onAdd != null && !single) {
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { scope.launch { scroll.scrollToItem(0) } }) { Text(gymString(R.string.scroll_to_top)) }
                Solid(gymString(R.string.read_exercise_count, selected.size), { onAdd(selected.toList()) }, Modifier.weight(1f), selected.isNotEmpty())
                TextButton(onClick = { selected = emptyList() }) { Text(gymString(R.string.clear_filters)) }
            }
        } else if (onAdd == null && scroll.firstVisibleItemIndex > 0) {
            TextButton(onClick = { scope.launch { scroll.scrollToItem(0) } }) { Text(gymString(R.string.scroll_to_top)) }
        }
    }
    menu?.let { row ->
        Options(row.displayName(), { menu = null }) {
            PickLine(gymString(if (row.favorite) R.string.favorite_remove else R.string.favorite_add), {
                write { dao.toggleFavorite(row.id, System.currentTimeMillis()) }
                menu = null
            })
            if (onAdd != null && !single && duplicates) {
                PickLine(gymString(R.string.select_once_more), { selected = selected + row.id; menu = null })
            }
            if (row.custom) {
                PickLine(gymString(R.string.edit_custom_exercise), { editing = row; menu = null })
                PickLine(gymString(R.string.delete_custom_exercise), { confirmDelete = row; menu = null })
            }
        }
    }
    confirmDelete?.let { row -> Confirm(gymString(R.string.delete_custom_exercise), gymString(R.string.archive_exercise_prompt), { confirmDelete = null }, {
        write {
            dao.archiveCustomExercise(row.id, System.currentTimeMillis())
            selected = selected.filterNot { it == row.id }
            confirmDelete = null
        }
    }) }
}

@Composable internal fun ChoiceStrip(values: List<String>, selected: String, choose: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { item ->
            val active = item == selected
            Text(optionLabel(item), Modifier.heightIn(min = 40.dp).clickable { choose(item) }.padding(horizontal = 8.dp, vertical = 10.dp),
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, fontSize = 13.sp)
        }
    }
}

internal fun muscles(value: String) = value.split(',', '/', '·').map(String::trim).filter(String::isNotEmpty)

@Composable internal fun Badge(label: String, active: Boolean = false) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CustomExerciseEditor(base: Exercise, catalog: List<Exercise>, close: () -> Unit, save: (Exercise) -> Unit) {
    var edit by remember(base.id) { mutableStateOf(base) }
    var chooser by rememberSaveable { mutableStateOf("") }
    var templateId by rememberSaveable { mutableStateOf<String?>(null) }
    val template = catalog.find { it.id == templateId }
    val muscleNames = remember(catalog) {
        catalog.flatMap { muscles(it.primaryMuscle) + muscles(it.secondaryMuscle) }.distinct().sorted()
    }
    val equipmentNames = remember(catalog) { (catalog.map { it.equipment } + "기타").filter { it.isNotBlank() }.distinct().sorted() }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize()) {
        TitleBar(gymString(if (base.nameKo.isEmpty()) R.string.add_custom_title else R.string.edit_custom_exercise), close)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight).padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(Modifier.weight(1f).fillMaxWidth().heightIn(min = 88.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { chooser = "template" }) {
                        Text(template?.displayName() ?: gymString(R.string.template_add))
                    }
                }
                OutlinedTextField(edit.nameKo, { edit = edit.copy(nameKo = it) }, Modifier.fillMaxWidth(),
                    label = { Text(gymString(R.string.required_movement_name)) }, singleLine = true)
                OutlinedTextField(edit.nameEn, { edit = edit.copy(nameEn = it) }, Modifier.fillMaxWidth(),
                    label = { Text(gymString(R.string.name_en_optional)) }, singleLine = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { chooser = "category" }, modifier = Modifier.weight(1f)) {
                        Text(optionLabel(edit.category).ifBlank { gymString(R.string.movement_category) })
                    }
                    OutlinedButton(onClick = { chooser = "equipment" }, modifier = Modifier.weight(1f)) {
                        Text(optionLabel(edit.equipment).ifBlank { gymString(R.string.movement_equipment) })
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { chooser = "primary" }, modifier = Modifier.weight(1f)) {
                        Text(displayMuscles(edit.primaryMuscle).ifBlank { gymString(R.string.primary_muscles) }, maxLines = 1)
                    }
                    OutlinedButton(onClick = { chooser = "secondary" }, modifier = Modifier.weight(1f)) {
                        Text(displayMuscles(edit.secondaryMuscle).ifBlank { gymString(R.string.secondary_muscles) }, maxLines = 1)
                    }
                }
                Solid(gymString(if (base.nameKo.isEmpty()) R.string.add else R.string.save), {
                    save(edit.copy(
                        nameKo = edit.nameKo.trim(), nameEn = edit.nameEn.trim(),
                        category = edit.category.ifBlank { "근력" }
                    ))
                }, Modifier.fillMaxWidth(), edit.nameKo.isNotBlank())
            }
        }
    }
    when (chooser) {
        "template" -> Options(gymString(R.string.choose_movement), { chooser = "" }) {
            catalog.filter { it.id != edit.id }.forEach { row ->
                PickLine(row.displayName(), {
                    edit = edit.copy(primaryMuscle = row.primaryMuscle, secondaryMuscle = row.secondaryMuscle,
                        equipment = row.equipment, category = row.category, weightMode = row.weightMode)
                    templateId = row.id
                    chooser = ""
                })
            }
        }
        "category", "equipment" -> {
            val category = chooser == "category"
            Options(gymString(if (category) R.string.movement_category else R.string.movement_equipment), { chooser = "" }) {
                val choices = if (category) listOf("근력", "맨몸", "기타") else equipmentNames
                choices.forEach { value ->
                    PickLine(optionLabel(value), {
                        edit = if (category) edit.copy(category = value) else edit.copy(
                            equipment = value, weightMode = if (value == "맨몸") "bodyweight" else "external"
                        )
                        chooser = ""
                    })
                }
            }
        }
        "primary", "secondary" -> {
            val primary = chooser == "primary"
            val selected = muscles(if (primary) edit.primaryMuscle else edit.secondaryMuscle)
            Options(gymString(if (primary) R.string.primary_muscles else R.string.secondary_muscles), { chooser = "" }) {
                muscleNames.forEach { muscle ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(muscle in selected, { checked ->
                            val values = if (checked) selected + muscle else selected - muscle
                            val joined = values.joinToString(",")
                            edit = if (primary) edit.copy(primaryMuscle = joined) else edit.copy(secondaryMuscle = joined)
                        })
                        Text(optionLabel(muscle))
                    }
                }
                TextButton(onClick = { chooser = "" }) { Text(gymString(R.string.done)) }
            }
        }
    }
}
