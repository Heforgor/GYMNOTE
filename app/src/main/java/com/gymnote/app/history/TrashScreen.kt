package com.gymnote.app.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuHeader
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.GymDesign
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.training.exerciseMergeParents
import com.gymnote.app.training.rememberWrite

private data class TrashItem(val id: String, val label: String, val kind: String, val deletedAt: Long)

@Composable
fun TrashScreen(db: GymDatabase, onBack: () -> Unit) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val notes by remember(db) { dao.notes() }.collectAsStateWithLifecycle(emptyList())
    val bodies by remember(db) { dao.bodies() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.exercises() }.collectAsStateWithLifecycle(emptyList())
    val mergeSettings by remember(dao) { dao.exerciseMergeParents() }.collectAsStateWithLifecycle(emptyList())
    val mergedIds = remember(mergeSettings) { exerciseMergeParents(mergeSettings).keys }
    val write = rememberWrite()
    val now = System.currentTimeMillis()
    val entries = remember(workouts, notes, bodies, exercises, mergedIds, now / dayMs) {
        buildList {
            for (row in workouts) row.deletedAt?.takeIf { inTrash(it, now) }?.let {
                add(TrashItem(row.id, row.title, if (row.status == "ROUTINE") "루틴" else "운동 기록", it))
            }
            for (row in notes) row.deletedAt?.takeIf { inTrash(it, now) }?.let {
                add(TrashItem(row.id, row.text.ifBlank { "첨부 메모" }, "메모", it))
            }
            for (row in bodies) row.deletedAt?.takeIf { inTrash(it, now) }?.let {
                add(TrashItem(row.id, row.date, "신체 기록", it))
            }
            for (row in exercises.filter { it.custom && it.id !in mergedIds }) row.deletedAt?.takeIf { inTrash(it, now) }?.let {
                add(TrashItem(row.id, row.nameKo, "커스텀 운동", it))
            }
        }.sortedByDescending { it.deletedAt }
    }
    var delete by remember { mutableStateOf<TrashItem?>(null) }
    Column(Modifier.fillMaxSize()) {
        MenuHeader(gymString(R.string.trash), onBack)
        LazyColumn(contentPadding = PaddingValues(GymDesign.menuInset),
            verticalArrangement = Arrangement.spacedBy(GymDesign.menuGap)) {
            if (entries.isEmpty()) item { Text(gymString(R.string.trash_empty), Modifier.padding(16.dp)) }
            items(entries, key = { "${it.kind}-${it.id}" }) { item ->
                MenuCard {
                Row(Modifier.fillMaxWidth().padding(GymDesign.menuInset), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(GymDesign.menuIconGap)) {
                    MenuIcon("trash", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(GymDesign.menuIcon))
                    Column(Modifier.weight(1f)) {
                        Text(item.label, maxLines = 2)
                        val days = ((item.deletedAt + trashDays * dayMs - now + dayMs - 1) / dayMs).coerceAtLeast(0)
                        Text("${item.kind} · ${days}일 남음", style = MaterialTheme.typography.bodySmall)
                    }
                    HistoryAction("복원") { write {
                        db.withTransaction {
                            when (item.kind) {
                                "루틴", "운동 기록" -> dao.restoreWorkout(item.id, item.deletedAt, System.currentTimeMillis())
                                "메모" -> dao.restoreNote(item.id, item.deletedAt)
                                "신체 기록" -> dao.restoreBody(item.id, item.deletedAt)
                                else -> dao.restoreExercise(item.id, item.deletedAt, System.currentTimeMillis())
                            }
                        }
                    } }
                    if (item.kind != "커스텀 운동") HistoryAction("삭제") { delete = item }
                }
                }
            }
        }
    }
    delete?.let { item ->
        HistoryConfirm("영구 삭제", "${item.label}을 영구 삭제할까요?", "삭제", { delete = null }) {
            write {
                when (item.kind) {
                    "루틴", "운동 기록" -> dao.purgeWorkout(item.id, item.deletedAt)
                    "메모" -> dao.purgeNote(item.id, item.deletedAt)
                    "신체 기록" -> dao.purgeBody(item.id, item.deletedAt)
                }
                delete = null
            }
        }
    }
}
