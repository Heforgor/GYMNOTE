package com.gymnote.app.training

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.Catalog
import com.gymnote.app.data.ExerciseSearchIndex
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseVisualAsset
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel

@Composable
internal fun ExerciseManagementMenu(
    row: Exercise,
    asset: ExerciseVisualAsset?,
    close: () -> Unit,
    notes: (() -> Unit)?,
    favorite: (() -> Unit)?,
    addAnother: (() -> Unit)?,
    edit: (() -> Unit)?,
    merge: (() -> Unit)?,
    delete: (() -> Unit)?,
    mergedCount: Int,
    manage: () -> Unit,
    details: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TrainingActionSheet(row.displayName(), close, showClose = true) {
        val actions = listOfNotNull(
            favorite?.let {
                ExerciseMenuItem(gymString(if (row.favorite) R.string.favorite_remove else R.string.favorite_add),
                    if (row.favorite) "heartFilled" else "heartOutline", it)
            },
            addAnother?.let { ExerciseMenuItem(gymString(R.string.select_once_more), "plusCircle", it) },
            edit?.let { ExerciseMenuItem(gymString(R.string.edit_custom_exercise), "pencil", it) },
            merge?.let { ExerciseMenuItem("기존 운동과 병합", "replace", it) },
            notes?.let { ExerciseMenuItem(gymString(R.string.show_notes), "note", it) },
            if (mergedCount > 0) ExerciseMenuItem("병합된 운동 관리", "link", manage, "병합된 운동 ${mergedCount}개") else null,
        )
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (actions.isNotEmpty()) MenuCard {
                actions.forEachIndexed { index, action ->
                    MenuAction(action.label, action.icon, detail = action.detail, separator = index < actions.lastIndex,
                        iconContent = {
                            when (action.icon) {
                                "heartOutline", "heartFilled", "plusCircle" -> CatalogMark(action.icon, colors.primary)
                                else -> EntryMark(action.icon, if (action.icon == "link") colors.primary else colors.onSurface,
                                    Modifier.size(19.dp))
                            }
                        }, onClick = action.click)
                }
            }
            delete?.let {
                MenuCard {
                    MenuAction(gymString(R.string.delete_custom_exercise), "trash",
                        rowInk = Color(0xFFFF6262), showChevron = false, onClick = it)
                }
            }
            MenuCard {
                Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ExerciseVisualPreview(asset, row.id, row.displayName(), gifButton = true)
                }
            }
            details()
        }
    }
}

private data class ExerciseMenuItem(val label: String, val icon: String, val click: () -> Unit, val detail: String = "")

@Composable
internal fun MergeExercisePicker(exercises: List<Exercise>, close: () -> Unit, choose: (Exercise) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val visuals = rememberExerciseVisuals()
    val index = remember(exercises) { ExerciseSearchIndex(exercises) }
    val rows = remember(exercises, query) {
        val rank = index.ranking(query)
        exercises.mapNotNull { row -> rank(row)?.let { row to it } }
            .sortedWith(compareBy<Pair<Exercise, Int>> { it.second }.thenBy { !Catalog.isStandard(it.first) })
            .map { it.first }
    }
    TrainingActionSheet("기존 운동과 병합", close, scrollContent = false) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            CatalogSearchField(query, { query = it }, gymString(R.string.exercise_search),
                Modifier.fillMaxWidth().padding(vertical = 8.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                if (rows.isEmpty()) item { Text(gymString(R.string.no_matching_exercises), Modifier.padding(vertical = 12.dp)) }
                items(rows, key = { it.id }) { row ->
                    val muscles = (muscles(displayMuscles(row.primaryMuscle)) + muscles(displayMuscles(row.secondaryMuscle)))
                        .distinct().take(3).joinToString(", ")
                    CatalogPickerRow(row, row.displayName(), muscles.ifBlank { optionLabel(row.category) }, 0, visuals[row.id],
                        open = { choose(row) }, favorite = {}, more = {}, trailing = {
                            EntryMark("next", CatalogDesign.muted, Modifier.padding(end = 4.dp).size(17.dp))
                        })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
internal fun ManageMergedExercises(
    db: GymDatabase,
    target: Exercise,
    sources: List<Exercise>,
    visuals: Map<String, ExerciseVisualAsset>,
    close: () -> Unit,
) {
    val context = LocalContext.current
    val mediaSettings by remember(db) { db.dao().mergedExerciseMedia() }.collectAsState(emptyList())
    val archivedMedia = remember(mediaSettings) { mediaSettings.associate { it.key to it.value } }
    var pending by remember(target.id) { mutableStateOf<Exercise?>(null) }
    var busy by remember(target.id) { mutableStateOf(false) }
    val write = rememberWrite()
    LaunchedEffect(sources.isEmpty()) { if (sources.isEmpty()) close() }
    if (sources.isEmpty()) return

    TrainingActionSheet("병합된 운동 관리", { if (!busy) close() }, scrollContent = false) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("분리할 운동을 선택하세요.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            MenuCard {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(sources, key = { it.id }) { source ->
                        Row(Modifier.animateItem().fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val visual = visuals[source.id] ?: mergedExerciseVisual(context, source.id, archivedMedia)
                            ZoomableExerciseThumbnail(source, source.displayName(), visual, Modifier.size(44.dp))
                            Text(source.displayName(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            OutlinedButton(
                                onClick = { pending = source }, enabled = !busy,
                                shape = RoundedCornerShape(CatalogDesign.corner),
                                border = BorderStroke(1.dp, CatalogDesign.accent),
                            ) { Text("분리", color = CatalogDesign.accent) }
                        }
                        if (source.id != sources.last().id) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    }
                }
            }
        }
    }
    pending?.let { source ->
        Confirm("운동 분리", "‘${source.displayName()}’과 이 운동에서 옮겨 온 기록을 복구할까요? 병합 후 ‘${target.displayName()}’에 새로 작성한 기록은 그대로 유지됩니다.",
            { if (!busy) pending = null }, {
                if (!busy) {
                    busy = true
                    write {
                        try {
                            recoverMergedExerciseMedia(context, db, source.id)
                            ExerciseMerges(db).split(source.id, target.id)
                            pending = null
                        } finally {
                            busy = false
                        }
                    }
                }
            }, "분리")
    }
}
