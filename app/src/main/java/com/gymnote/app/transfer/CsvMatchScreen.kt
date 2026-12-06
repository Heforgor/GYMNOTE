package com.gymnote.app.transfer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.exerciseSearchKey
import com.gymnote.app.data.isCardio
import com.gymnote.app.training.CatalogSearchField
import com.gymnote.app.training.SearchableExerciseSheet
import com.gymnote.app.training.rememberWrite
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.displayName

private val CsvMatchKind.label get() = when (this) {
    CsvMatchKind.AUTOMATIC -> "자동 매칭"
    CsvMatchKind.MANUAL -> "수동 매칭"
    CsvMatchKind.UNMATCHED -> "미매칭"
}

@Composable
internal fun CsvMatchScreen(db: GymDatabase) {
    val dao = db.dao()
    val settings by remember(dao) { dao.csvMatchSettingsFlow() }.collectAsStateWithLifecycle(emptyList())
    val counts by remember(dao) { dao.csvSourceCounts() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(dao) { dao.exercises() }.collectAsStateWithLifecycle(emptyList())
    val entries = remember(settings, counts) { csvMatches(settings, counts) }
    val catalog = remember(exercises) { exercises.filter { it.deletedAt == null }.associateBy { it.id } }
    val matcher = remember(exercises, settings) {
        CsvExerciseMatcher(exercises, settings.associate { it.key to it.value })
    }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<CsvMatchKind?>(null) }
    var choosing by remember { mutableStateOf<CsvMatch?>(null) }
    var pending by remember { mutableStateOf<Pair<CsvMatch, Exercise>?>(null) }
    var saving by remember { mutableStateOf(false) }
    val write = rememberWrite()
    val colors = MaterialTheme.colorScheme
    val key = exerciseSearchKey(query)
    val rows = entries.map { match ->
        val target = catalog[match.target]
        (if (target == null) match.copy(kind = CsvMatchKind.UNMATCHED) else match) to target
    }.filter { (match, target) ->
        (filter == null || match.kind == filter) && (exerciseSearchKey(match.name).contains(key) ||
            exerciseSearchKey(target?.displayName().orEmpty()).contains(key))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        CatalogSearchField(query, { query = it }, "운동 이름 검색", Modifier.fillMaxWidth().padding(vertical = 6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            (listOf(null) + CsvMatchKind.entries).forEach { mode ->
                FilterChip(selected = filter == mode, onClick = { filter = mode },
                    label = { Text(mode?.label ?: "전체", style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = colors.surfaceVariant, selectedContainerColor = colors.primary,
                        selectedLabelColor = colors.onPrimary))
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (entries.isEmpty()) item {
                Text("아직 관리할 CSV 연결이 없습니다.", style = MaterialTheme.typography.bodyMedium)
            } else if (rows.isEmpty()) item {
                Text("조건에 맞는 연결이 없습니다.", style = MaterialTheme.typography.bodyMedium)
            }
            items(rows, key = { it.first.source }) { (match, exercise) ->
                val suggested = matcher.recommendation(match)
                MenuCard {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(match.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(match.kind.label, color = if (match.kind == CsvMatchKind.UNMATCHED)
                                (if (colors.background.red > .5f) androidx.compose.ui.graphics.Color(0xFF795700)
                                else androidx.compose.ui.graphics.Color(0xFFFFCA5F)) else colors.primary,
                                style = MaterialTheme.typography.labelMedium)
                        }
                        Text("CSV 원본 · ${match.sets}세트", color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                        HorizontalDivider()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("현재 연결된 운동", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                Text(exercise?.displayName() ?: "연결된 운동 없음")
                            }
                            FilledTonalButton(onClick = { choosing = match }, enabled = !saving) { Text("종목 변경") }
                        }
                        if (suggested != null) {
                            TextButton(onClick = { pending = match to suggested }, enabled = !saving) {
                                Text("추천: ${suggested.displayName()}")
                            }
                        }
                    }
                }
            }
            item {
                Text("출처가 저장되기 전에 가져온 기록은 원본 종목을 확인할 수 없어 여기에 표시되거나 이동되지 않습니다.",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
            }
        }
    }
    choosing?.let { match ->
        SearchableExerciseSheet("변경할 운동", catalog.values.filter { match.isFleek || !it.isCardio },
            close = { choosing = null }) { exercise ->
            choosing = null
            pending = match to exercise
        }
    }
    pending?.let { (match, exercise) ->
        AlertDialog(onDismissRequest = { if (!saving) pending = null }, title = { Text("운동 매칭 변경") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MenuCard {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("기존 연결", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            Text(catalog[match.target]?.displayName() ?: "연결된 운동 없음")
                            Text("↓", Modifier.align(Alignment.CenterHorizontally), color = colors.primary)
                            Text("변경할 운동", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            Text(exercise.displayName(), color = colors.primary)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("변경 대상 기록")
                        Text("${match.sets}세트", style = MaterialTheme.typography.titleSmall)
                    }
                    HorizontalDivider()
                    Text("✓ 기존 무게, 횟수, 날짜 및 메모 유지")
                    Text("✓ 다음 CSV 가져오기에도 변경 사항 적용")
                }
            }, dismissButton = { TextButton(onClick = { pending = null }, enabled = !saving) { Text("취소") } },
            confirmButton = {
                Button(enabled = !saving, onClick = {
                    saving = true
                    write {
                        try {
                            changeCsvMatch(db, match, exercise.id)
                            pending = null
                        } finally {
                            saving = false
                        }
                    }
                }) { Text("매칭 변경") }
            })
    }
}
