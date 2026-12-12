package com.gymnote.app.training

import com.gymnote.app.metrics.DetailChoices

import com.gymnote.app.ui.exerciseName
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuHeader
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private data class CatalogSortKey(val nonstandard: Boolean, val legacy: Boolean, val name: String)

@Composable fun CatalogScreen(db: GymDatabase, onBack: () -> Unit) = ExercisePicker(db, onBack, menuLayout = true)

@Composable fun ExercisePicker(db: GymDatabase, onBack: () -> Unit, single: Boolean = false,
    menuLayout: Boolean = false, allowCardioSelection: Boolean = false,
    stageCustomExercise: ((Exercise) -> Unit)? = null, stagedExercises: List<Exercise> = emptyList(),
    statisticsUsage: Map<String, Pair<Int, Long>>? = null, selectionFilter: ((Exercise) -> Boolean)? = null,
    onAdd: ((List<String>) -> Unit)? = null)  {
    val dao = db.dao()
    val context = LocalContext.current
    val all by remember(db) { dao.exercises() }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val write = rememberWrite()
    val scroll = rememberLazyListState()
    val scrolledDown by remember(scroll) { derivedStateOf { scroll.firstVisibleItemIndex > 0 } }
    var selected by rememberSaveable(stateSaver = listSaver<List<String>, String>(
        save = { it }, restore = { it.toList() }
    )) { mutableStateOf(emptyList<String>()) }
    var tab by rememberSaveable { mutableStateOf(if (statisticsUsage == null) "전체" else "자주하는") }
    var muscle by rememberSaveable { mutableStateOf("전체") }
    var equipment by rememberSaveable { mutableStateOf("전체") }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Exercise?>(null) }
    var notesFor by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Exercise?>(null) }
    var confirmDelete by remember { mutableStateOf<Exercise?>(null) }
    var mergeSource by remember { mutableStateOf<Exercise?>(null) }
    var manageMerges by remember { mutableStateOf<Exercise?>(null) }
    val mergeSettings by remember(dao) { dao.exerciseMergeParents() }.collectAsState(emptyList())
    val mergedByTarget = remember(mergeSettings, all) {
        val parents = exerciseMergeParents(mergeSettings)
        all.filter { it.custom && it.deletedAt != null && it.id in parents }
            .mapNotNull { exercise ->
                runCatching { mergeRoot(exercise.id, parents) }.getOrNull()?.let { it to exercise }
            }.groupBy({ it.first }, { it.second })
    }
    var mergeResult by remember { mutableStateOf<String?>(null) }
    var seedError by remember { mutableStateOf(false) }
    var dataset by remember(db) { mutableStateOf<Map<String, DatasetEntry>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val language = LocalOptions.current["language"]
    val duplicates = LocalOptions.current["duplicates"] != "false"
    val visuals = rememberExerciseVisuals()
    LaunchedEffect(db, retry) {
        try {
            dataset = ExerciseDataset.install(context, db)
            seedError = false
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            seedError = true
        }
    }
    val catalog = remember(all, stagedExercises) { (all + stagedExercises).filter { it.deletedAt == null } }
    val duplicateTitles = remember(dataset, language) {
        dataset.orEmpty().values.filter { canonicalExerciseId(it.exercise.id) == it.exercise.id }.groupingBy { exerciseName(it.exercise.nameKo, it.exercise.nameEn, language) }
            .eachCount().filterValues { it > 1 }.keys
    }
    val usage = if (statisticsUsage != null) statisticsUsage else {
        val rows by remember(db) { dao.catalogExerciseUsage() }.collectAsStateWithLifecycle(emptyList())
        remember(rows) { rows.associate { it.exerciseId to (it.sessionCount to it.lastUsedAt) } }
    }
    if (editing != null) {
        val original = editing!!
        CustomExerciseEditor(original, catalog, { editing = null }, menuLayout,
            editMedia = stageCustomExercise == null && catalog.any { it.id == original.id }) { exercise ->
            if (stageCustomExercise != null && catalog.none { it.id == original.id }) {
                editing = null
                stageCustomExercise(exercise)
            } else write { dao.save(exercise.copy(updatedAt = System.currentTimeMillis())); editing = null }
        }
        return
    }
    BackHandler(onBack = onBack)
    val d = CatalogDesign
    val openCustom = { editing = Exercise(nameKo = "", custom = true) }
    val searchIndex = remember(catalog) { ExerciseSearchIndex(catalog) }
    val sortKeys = remember(catalog, language) {
        catalog.associate { row ->
            row.id to CatalogSortKey(!Catalog.isStandard(row), row.isLegacyCatalog,
                exerciseName(row.nameKo, row.nameEn, language))
        }
    }
    val hasExternalUsage = statisticsUsage != null
    // Evaluate the caller's predicate on the UI thread. Search uses immutable inputs.
    val candidates = remember(catalog, selectionFilter) {
        selectionFilter?.let(catalog::filter) ?: catalog
    }
    val searchQuery = query
    val searchTab = tab
    val searchEquipment = equipment
    val searchMuscle = muscle
    val searchDataset = dataset
    val hasSelectionFilter = selectionFilter != null
    var matches by remember(selectionFilter, hasExternalUsage) { mutableStateOf(emptyList<Exercise>()) }
    LaunchedEffect(candidates, searchDataset, searchIndex, sortKeys, searchQuery, searchTab,
        searchEquipment, searchMuscle, usage, hasExternalUsage, hasSelectionFilter) {
        val result = withContext(Dispatchers.Default) {
            val rank = searchIndex.ranking(searchQuery)
            val rows = candidates.asSequence().filter { row ->
                coroutineContext.ensureActive()
                (!hasExternalUsage || row.id in usage) && row.matchesPickerEquipment(searchEquipment) &&
                    row.matchesPickerMuscle(searchMuscle, searchDataset?.get(row.id)?.filterMuscles) &&
                    when (searchTab) {
                        "좋아하는" -> row.favorite
                        "커스텀" -> row.custom
                        "자주하는", "최근" -> row.id in usage
                        else -> hasExternalUsage || hasSelectionFilter ||
                            row.isVisibleInBasicPicker(searchDataset.orEmpty().keys, searchQuery)
                    }
            }.mapNotNull { row -> rank(row)?.let { row to it } }.toList()
            val byRank = compareBy<Pair<Exercise, Int>> { it.second }
            val order = when (searchTab) {
                "자주하는" -> byRank.thenByDescending { usage[it.first.id]?.first }
                "최근" -> byRank.thenByDescending { usage[it.first.id]?.second }
                else -> byRank.thenBy { sortKeys.getValue(it.first.id).nonstandard }
                    .thenBy { sortKeys.getValue(it.first.id).legacy }
                    .thenBy { sortKeys.getValue(it.first.id).name }
            }
            rows.sortedWith(order).map { it.first }
        }
        if (searchQuery == query && searchTab == tab && searchEquipment == equipment && searchMuscle == muscle) {
            matches = result
        }
    }
    Column(Modifier.fillMaxSize().background(d.background)) {
        if (menuLayout) {
            MenuHeader(gymString(R.string.exercise_catalog), onBack)
            MenuCard { CatalogSearchBar(query, { query = it }, null, openCustom) }
        } else CatalogSearchBar(query, { query = it }, onBack, openCustom.takeIf { statisticsUsage == null })
        val collectionFilters = if (statisticsUsage == null) CatalogDesign.collectionFilters
            else listOf("전체", "자주하는", "최근", "좋아하는")
        CatalogFilterStrip(collectionFilters, tab, d.collection) { tab = it }
        if (statisticsUsage == null) CatalogFilterStrip(CatalogDesign.muscleFilters, muscle, d.muscle) { muscle = it }
        if (statisticsUsage == null) CatalogFilterStrip(CatalogDesign.equipmentFilters, equipment, d.equipment) { equipment = it }
        if (statisticsUsage == null) TextButton(onClick = openCustom, modifier = Modifier.align(Alignment.CenterHorizontally)
            .heightIn(min = d.customHeight)) {
            CatalogMark("plusCircle", d.accent)
            Spacer(Modifier.width(d.controlGap))
            Text(gymString(R.string.add_custom_exercise).removePrefix("＋ "), color = d.accent, fontWeight = FontWeight.Bold)
        }
        if (seedError) TextButton(onClick = { retry++ }) { Text(gymString(R.string.retry_catalog)) }
        val hasSelection = onAdd != null && !single && selected.isNotEmpty()
        val showControls = hasSelection || scrolledDown
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), state = scroll,
                contentPadding = PaddingValues(bottom = if (showControls) GymHomeActionHeight + 16.dp else 0.dp)) {
                if (matches.isEmpty() && !seedError) item {
                    Text(gymString(if (dataset == null) R.string.loading_catalog else R.string.no_matching_exercises),
                        Modifier.padding(d.textInset), color = d.muted)
                }
                items(matches, key = { it.id }) { row ->
                    val count = selected.count { it == row.id }
                    val definition = dataset?.get(row.id)
                    val title = row.displayName()
                    val muscleLabel = if (row.isCardio) gymString(R.string.catalog_cardio)
                        else if (language == "en" && definition != null) definition.target.replaceFirstChar(Char::uppercaseChar)
                        else displayMuscles(row.primaryMuscle)
                    val secondary = if (language == "en") optionLabel(row.equipment)
                        else displayMuscles(row.secondaryMuscle)
                    val subtitle = if (language != "en") (muscles(muscleLabel) + muscles(secondary)).distinct().take(3)
                        .joinToString(", ")
                    else listOf(muscleLabel, secondary).filter(String::isNotBlank).joinToString(" · ")
                    val discriminator = definition?.sourceId?.takeIf { title in duplicateTitles }
                    CatalogPickerRow(row, title, listOfNotNull(subtitle.takeIf(String::isNotBlank), discriminator).joinToString(" · "),
                        count, visuals[row.id],
                        open = {
                            if (onAdd == null || (row.isCardio && !allowCardioSelection)) menu = row
                            else if (single) onAdd(listOf(row.id))
                            else selected = if (count == 0) selected + row.id else selected.filterNot { it == row.id }
                        },
                        favoriteEnabled = stageCustomExercise == null,
                        sessionCount = statisticsUsage?.get(row.id)?.first,
                        favorite = { write { dao.toggleFavorite(row.id, System.currentTimeMillis()) } },
                        more = { menu = row })
                }
            }
            if (showControls) Box(Modifier.align(if (hasSelection) Alignment.BottomCenter else Alignment.BottomStart)
                .padding(horizontal = 13.dp, vertical = 8.dp)) {
                CatalogSelectionBar(if (hasSelection) selected.size else 0,
                    { scope.launch { scroll.animateScrollToItem(0) } },
                    { onAdd?.invoke(selected.toList()) }, { selected = emptyList() })
            }
        }
    }
    menu?.let { row ->
        val addAnother = onAdd != null && !single && duplicates && (!row.isCardio || allowCardioSelection)
        val mergedCount = mergedByTarget[row.id].orEmpty().size
        val openNotes = { notesFor = row.id; menu = null }
        val toggleFavorite = {
            write { dao.toggleFavorite(row.id, System.currentTimeMillis()) }
            menu = null
        }
        val selectAnother = { selected = selected + row.id; menu = null }
        val manage = { manageMerges = row; menu = null }
        ExerciseManagementMenu(
            row = row, asset = visuals[row.id], close = { menu = null },
            notes = openNotes.takeIf { onAdd == null },
            favorite = toggleFavorite.takeIf { stageCustomExercise == null },
            addAnother = selectAnother.takeIf { addAnother },
            edit = { editing = row; menu = null }.takeIf { row.custom && stageCustomExercise == null },
            merge = { mergeSource = row; menu = null }.takeIf { row.custom && stageCustomExercise == null },
            delete = { confirmDelete = row; menu = null }.takeIf { row.custom && stageCustomExercise == null },
            mergedCount = mergedCount, manage = manage,
            details = { CatalogDetails(row, dataset?.get(row.id), language == "en", allowCardioSelection) },
        )
    }
    mergeSource?.let { source ->
        MergeCustomExercise(db, source, all.filter { it.id != source.id && it.deletedAt == null },
            close = { mergeSource = null }) {
            selected = selected.filterNot { selectedId -> selectedId == source.id }
            mergeSource = null
            mergeResult = it
        }
    }
    manageMerges?.let { target ->
        ManageMergedExercises(db, target, mergedByTarget[target.id].orEmpty(), visuals) { manageMerges = null }
    }
    mergeResult?.let { message ->
        AlertDialog(onDismissRequest = { mergeResult = null }, title = { Text("운동 병합 완료") },
            text = { Text(message) }, confirmButton = {
                TextButton(onClick = { mergeResult = null }) { Text(gymString(R.string.confirm)) }
            })
    }
    notesFor?.let { id ->
        val notes by remember(dao, id) { dao.exerciseNotes(id) }.collectAsState(emptyList())
        ExerciseNotes(db, id, all.find { it.id == id }?.displayName().orEmpty(), notes, LocalOptions.current["noteHelpClosed"] != "true") { notesFor = null }
    }
    confirmDelete?.let { row -> Confirm(gymString(R.string.delete_custom_exercise), gymString(R.string.archive_exercise_prompt), { confirmDelete = null }, {
        write {
            ExerciseMerges(db).archive(row.id)
            selected = selected.filterNot { it == row.id }
            confirmDelete = null
        }
    }) }
}

@Composable
private fun CatalogDetails(row: Exercise, entry: DatasetEntry?, english: Boolean, allowCardioSelection: Boolean) {
    val colors = MaterialTheme.colorScheme
    val primary = if (english && entry != null) entry.target else displayMuscles(row.primaryMuscle)
    val secondary = if (english && entry != null) entry.secondaryMuscles.joinToString(", ") else displayMuscles(row.secondaryMuscle)
    val info = listOf(
        "분류" to optionLabel(row.category),
        "장비" to optionLabel(row.equipment),
        "주동근" to primary,
        "보조근" to secondary,
    )
    Text("운동 정보", Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall)
    MenuCard {
        info.forEachIndexed { index, (label, value) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text(value.ifBlank { "—" }, Modifier.weight(1f),
                    color = if (index == 2) colors.primary else colors.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End, style = MaterialTheme.typography.bodyMedium)
            }
            if (index < info.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
        }
    }
    if (row.isCardio && !allowCardioSelection) Text(gymString(R.string.catalog_cardio_read_only), color = colors.primary)
    val instructions = if (english) entry?.instructionsEn else entry?.instructionsKo
    val steps = instructions.orEmpty().split(Regex("(?<=[.!?])\\s+|\\n+"))
        .map(String::trim).filter(String::isNotEmpty)
    if (steps.isNotEmpty()) {
        Text(gymString(R.string.catalog_instructions), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall)
        MenuCard {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                steps.forEachIndexed { index, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(22.dp).background(colors.primary.copy(alpha = .14f),
                            androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                            Text((index + 1).toString(), color = colors.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(step, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    val sourceId = entry?.sourceId ?: row.sourceId
    if (row.nameEn.isNotBlank() || sourceId != null) {
        var expanded by rememberSaveable(row.id) { mutableStateOf(false) }
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            Text("상세 운동 정보", Modifier.weight(1f), color = colors.onSurfaceVariant)
            EntryMark("next", colors.onSurfaceVariant, Modifier.size(16.dp).rotate(if (expanded) -90f else 90f))
        }
        androidx.compose.animation.AnimatedVisibility(visible = expanded) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (row.nameEn.isNotBlank()) Text(row.nameEn, style = MaterialTheme.typography.bodyMedium)
                sourceId?.let { Text(gymString(R.string.catalog_source_id, it), style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchableExerciseSheet(
    title: String,
    exercises: List<Exercise>,
    close: () -> Unit,
    choose: (Exercise) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val visuals = rememberExerciseVisuals()
    val results = remember(exercises, query) {
        val rank = ExerciseSearchIndex(exercises).ranking(query)
        exercises.mapNotNull { row -> rank(row)?.let { row to it } }
            .sortedWith(compareBy<Pair<Exercise, Int>> { it.second }.thenBy { !Catalog.isStandard(it.first) })
            .map { it.first }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { CatalogMark("search", MaterialTheme.colorScheme.onSurfaceVariant, gymString(R.string.exercise_search)) })
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (results.isEmpty()) item { Text(gymString(R.string.no_matching_exercises), Modifier.padding(vertical = 12.dp)) }
                items(results, key = { it.id }) { row ->
                    val label = row.displayName()
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ZoomableExerciseThumbnail(row, label, visuals[row.id], Modifier.size(44.dp))
                        Box(Modifier.weight(1f)) { PickLine(label, { choose(row) }) }
                    }
                }
            }
        }
    }
}

internal fun exerciseUsage(
    workouts: List<Workout>, instances: List<WorkoutExercise>, sets: List<WorkoutSet>,
): Map<String, Pair<Int, Long>> {
    val dates = workouts.filter { it.status == "FINISHED" && it.deletedAt == null }
        .associate { it.id to (it.endedAt ?: it.createdAt) }
    val completed = sets.filter { it.done }.map { it.instanceId }.toHashSet()
    return instances.filter { it.workoutId in dates && it.id in completed }
        .distinctBy { it.exerciseId to it.workoutId }.groupBy { it.exerciseId }
        .mapValues { (_, rows) -> rows.size to rows.maxOf { dates.getValue(it.workoutId) } }
}

internal fun Exercise.isVisibleInBasicPicker(datasetIds: Set<String>, query: String): Boolean =
    !isLegacyCatalog || id in datasetIds || query.isNotBlank()

internal fun muscles(value: String) = value.split(',', '/', '·').map(String::trim).filter(String::isNotEmpty)

@Composable internal fun Badge(label: String, active: Boolean = false) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Text(label, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CustomExerciseEditor(
    base: Exercise, catalog: List<Exercise>, close: () -> Unit, menuLayout: Boolean,
    editMedia: Boolean, save: (Exercise) -> Unit,
) {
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
        val title = gymString(if (base.nameKo.isEmpty()) R.string.add_custom_title else R.string.edit_custom_exercise)
        if (menuLayout) MenuHeader(title, close) else TitleBar(title, close)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = this.maxHeight).padding(horizontal = 8.dp, vertical = 8.dp),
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
                if (editMedia) CustomExerciseMedia(base.id)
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
        "template" -> SearchableExerciseSheet(gymString(R.string.choose_movement),
            remember(catalog, edit.id) { catalog.filter { it.id != edit.id && !it.isCardio } }, { chooser = "" }) { row ->
            edit = edit.copy(primaryMuscle = row.primaryMuscle, secondaryMuscle = row.secondaryMuscle,
                equipment = row.equipment, category = row.category, weightMode = row.weightMode)
            templateId = row.id
            chooser = ""
        }
        "category", "equipment" -> {
            val category = chooser == "category"
            val choices = if (category) listOf("근력", "맨몸", "기타") else equipmentNames
            val selected = if (category) edit.category else edit.equipment
            DetailChoices(gymString(if (category) R.string.movement_category else R.string.movement_equipment),
                choices.map { optionLabel(it) }, choices.indexOf(selected), { chooser = "" }) { index ->
                val value = choices[index]
                edit = if (category) edit.copy(category = value) else edit.copy(
                    equipment = value, weightMode = if (value == "맨몸") "bodyweight" else "external"
                )
                chooser = ""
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
