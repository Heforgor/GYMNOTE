package com.gymnote.app.training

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.data.*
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
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var tab by rememberSaveable { mutableStateOf("전체") }
    var muscle by rememberSaveable { mutableStateOf("") }
    var equipment by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf<Exercise?>(null) }
    var editing by remember { mutableStateOf<Exercise?>(null) }
    var confirmDelete by remember { mutableStateOf<Exercise?>(null) }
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
            write { dao.save(exercise); editing = null }
        }
        return
    }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ 뒤로") }
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), placeholder = { Text("운동 검색") }, singleLine = true)
        }
        ChoiceStrip(listOf("전체", "좋아하는", "자주하는", "최근", "커스텀"), tab) { tab = it }
        ChoiceStrip(listOf("모든 근육") + catalog.flatMap { muscles(it.primaryMuscle) + muscles(it.secondaryMuscle) }.distinct().sorted(), muscle.ifEmpty { "모든 근육" }) { muscle = if (it == "모든 근육") "" else it }
        ChoiceStrip(listOf("모든 장비") + catalog.map { it.equipment }.filter { it.isNotBlank() }.distinct().sorted(), equipment.ifEmpty { "모든 장비" }) { equipment = if (it == "모든 장비") "" else it }
        val matches = remember(catalog, query, tab, equipment, muscle, usage) {
            val q = query.trim().replace(" ", "")
            val rows = catalog.filter { row ->
                (equipment.isEmpty() || equipment == row.equipment) &&
                    (muscle.isEmpty() || muscle in muscles(row.primaryMuscle) || muscle in muscles(row.secondaryMuscle)) &&
                    listOf(row.nameKo, row.nameEn, row.aliases).any { it.replace(" ", "").contains(q, ignoreCase = true) } &&
                    when (tab) { "좋아하는" -> row.favorite; "커스텀" -> row.custom; "최근", "자주하는" -> row.id in usage; else -> true }
            }
            when (tab) { "자주하는" -> rows.sortedByDescending { usage[it.id]?.first }; "최근" -> rows.sortedByDescending { usage[it.id]?.second }; else -> rows.sortedBy { it.nameKo } }
        }
        TextButton(onClick = { editing = Exercise(nameKo = "", custom = true) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("＋ 커스텀 운동 추가") }
        LazyColumn(Modifier.weight(1f), state = scroll) {
            if (matches.isEmpty()) item { Text("표시할 운동이 없습니다", Modifier.padding(16.dp)) }
            items(matches, key = { it.id }) { row ->
                val n = selected.count { it == row.id }
                Row(Modifier.fillMaxWidth().clickable {
                    if (onAdd == null) menu = row
                    else if (single) onAdd(listOf(row.id))
                    else selected = ArrayList(if (n == 0) selected + row.id else selected.filterNot { it == row.id })
                }.padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(if (n > 0) "✓$n" else row.primaryMuscle.take(2).ifEmpty { "G" }, n > 0)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(row.nameKo, fontWeight = FontWeight.SemiBold)
                        Text(listOf(row.primaryMuscle, row.equipment).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp)
                    }
                    TextButton(onClick = { menu = row }) { Text("•••") }
                }
            }
        }
        if (onAdd != null && !single) {
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { scope.launch { scroll.scrollToItem(0) } }) { Text("↑ 맨 위") }
                Solid("＋ ${selected.size} 운동 추가", { onAdd(selected.toList()) }, Modifier.weight(1f), selected.isNotEmpty())
                TextButton(onClick = { selected = arrayListOf() }) { Text("초기화") }
            }
        }
    }
    menu?.let { row ->
        Options(row.nameKo, { menu = null }) {
            PickLine(if (row.favorite) "즐겨찾기 해제" else "즐겨찾기 등록", { write { dao.save(row.copy(favorite = !row.favorite)) }; menu = null })
            if (onAdd != null && !single) PickLine("이 운동 1개 더 선택", { selected = ArrayList(selected + row.id); menu = null })
            if (row.custom) {
                PickLine("커스텀 운동 수정", { editing = row; menu = null })
                PickLine("커스텀 운동 삭제", { confirmDelete = row; menu = null })
            }
        }
    }
    confirmDelete?.let { row -> Confirm("커스텀 운동 삭제", "목록에서 숨깁니다. 기존 운동 기록은 보존됩니다.", { confirmDelete = null }, {
        write { dao.save(row.copy(deletedAt = System.currentTimeMillis())); selected = ArrayList(selected.filterNot { it == row.id }); confirmDelete = null }
    }) }
}

@Composable internal fun ChoiceStrip(values: List<String>, selected: String, choose: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { item ->
            val active = item == selected
            Text(item, Modifier.clickable { choose(item) }.padding(horizontal = 6.dp, vertical = 7.dp),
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

@Composable private fun CustomExerciseEditor(base: Exercise, catalog: List<Exercise>, close: () -> Unit, save: (Exercise) -> Unit) {
    var edit by remember(base.id) { mutableStateOf(base) }
    var template by remember { mutableStateOf(false) }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TitleBar("커스텀 운동", close)
        TextButton(onClick = { template = true }) { Text("＋ 기존 동작에서 불러오기") }
        OutlinedTextField(edit.nameKo, { edit = edit.copy(nameKo = it) }, Modifier.fillMaxWidth(), label = { Text("운동명") }, singleLine = true)
        OutlinedTextField(edit.nameEn, { edit = edit.copy(nameEn = it) }, Modifier.fillMaxWidth(), label = { Text("영어 이름") }, singleLine = true)
        OutlinedTextField(edit.category, { edit = edit.copy(category = it) }, Modifier.fillMaxWidth(), label = { Text("카테고리") }, singleLine = true)
        OutlinedTextField(edit.equipment, { edit = edit.copy(equipment = it) }, Modifier.fillMaxWidth(), label = { Text("장비") }, singleLine = true)
        OutlinedTextField(edit.primaryMuscle, { edit = edit.copy(primaryMuscle = it) }, Modifier.fillMaxWidth(), label = { Text("주동근") }, singleLine = true)
        OutlinedTextField(edit.secondaryMuscle, { edit = edit.copy(secondaryMuscle = it) }, Modifier.fillMaxWidth(), label = { Text("보조근") }, singleLine = true)
        Solid("저장", { save(edit.copy(nameKo = edit.nameKo.trim())) }, Modifier.fillMaxWidth(), edit.nameKo.isNotBlank())
    }
    if (template) Options("기존 동작 선택", { template = false }) {
        catalog.filter { it.id != edit.id }.forEach { row ->
            PickLine(row.nameKo, { edit = edit.copy(primaryMuscle = row.primaryMuscle, secondaryMuscle = row.secondaryMuscle, equipment = row.equipment, category = row.category); template = false })
        }
    }
}
