package com.gymnote.app.metrics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.training.workoutMuscleGroups
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString

private val d = StatsDesign

@Composable
internal fun PersonalRecordsPage(db: GymDatabase, back: () -> Unit) {
    val data = rememberDetailData(db, committedRecords = true)
    val numberColor = if (MaterialTheme.colorScheme.surface.luminance() > .5f) d.text else Color.White
    val achievements = remember(data.records, data.formula) { accomplishments(data.records, data.formula) }
    var expandedIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var history by rememberSaveable { mutableStateOf<String?>(null) }
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(emptyList())
    val primary = remember(catalog) { catalog.associate { it.id to it.primaryMuscle } }
    val categories = listOf(StatsMuscle.Chest, StatsMuscle.Back, StatsMuscle.Shoulder, StatsMuscle.Arms, StatsMuscle.Legs, StatsMuscle.Core)
    val labels = listOf(gymString(R.string.all)) + categories.map {
        gymString(if (it == StatsMuscle.Legs) R.string.pr_lower_body else it.label)
    } + gymString(R.string.equipment_other)
    var category by rememberSaveable { mutableIntStateOf(0) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    val records = remember(achievements, category, primary) {
        if (category == 0) achievements else achievements.filter { event ->
            val movement = event.movement ?: return@filter false
            val regions = workoutMuscleGroups(primary[movement.exerciseId] ?: movement.primaryMuscle)
            val selected = categories.getOrNull(category - 1)
            if (selected == null) categories.none { it.matches(regions) } else selected.matches(regions)
        }
    }
    Column(Modifier.fillMaxSize().background(d.background)) {
        DetailHeader(gymString(R.string.pr_history), back) { DetailSelector(labels[category]) { showCategories = true } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = d.inset, vertical = d.detailPadding), verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
            StatsPlace(db, data)
            val groups = records.filter { it.movement != null }.groupBy { requireNotNull(it.movement).exerciseId }
            val daily = records.filter { it.kind == RecordKind.DailyVolume }
            if (records.isEmpty()) Text(gymString(R.string.no_pr_in_period), color = d.muted, fontSize = d.body)
            Column(verticalArrangement = Arrangement.spacedBy(d.detailPadding)) {
                groups.forEach { (id, recordsForExercise) ->
                    val movement = requireNotNull(recordsForExercise.first().movement)
                    val title = movement.displayName()
                    val expanded = id in expandedIds
                    DetailCard(Modifier.fillMaxWidth().animateContentSize(tween(GymMotion.expand))) {
                        Row(Modifier.fillMaxWidth().heightIn(min = d.statsLinkContentHeight).clickable(role = Role.Button) {
                            expandedIds = if (expanded) expandedIds - id else expandedIds + id
                        }, verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                            MenuIcon("trophy", d.bodyYellow, Modifier.size(d.detailIcon))
                            Text(title, Modifier.weight(1f), color = d.text, fontSize = d.body, fontWeight = FontWeight.Bold)
                            DetailArrow(up = expanded)
                        }
                        if (expanded) {
                            HorizontalDivider(color = d.divider)
                            val best = recordsForExercise.groupBy { it.kind }.mapValues { (_, events) ->
                                events.maxWithOrNull(compareBy<Achievement> { it.value }.thenBy { it.date })
                            }
                            for (pair in listOf(
                                listOf(RecordKind.MaximumWeight, RecordKind.EstimatedOneRm),
                                listOf(RecordKind.Repetitions, RecordKind.ExerciseVolume),
                            )) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                                    pair.forEach { kind ->
                                        val item = best[kind]
                                        val isReps = kind == RecordKind.Repetitions
                                        val value = item?.value?.let { if (isReps) detailNumber(it) else detailNumber(data.mass(it)) } ?: "—"
                                        StatTile(recordLabel(kind, item, data), value,
                                            if (isReps) gymString(R.string.stats_count_reps) else data.unit,
                                            Modifier.weight(1f), emphasized = true, valueColor = numberColor,
                                            note = dateOrNull(item?.date.orEmpty())?.statsDate(full = true) ?: "—")
                                    }
                                }
                            }
                            if (recordsForExercise.groupingBy { it.kind }.eachCount().values.any { it > 1 }) {
                                TextButton(onClick = { history = id }) { Text(gymString(R.string.stats_records_more), color = d.lime) }
                            }
                        }
                    }
                }
                if (daily.isNotEmpty()) {
                    DetailCard(Modifier.fillMaxWidth().clickable(role = Role.Button) { history = "" }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                            MenuIcon("trophy", d.bodyYellow, Modifier.size(d.detailIcon))
                            Text(gymString(R.string.record_volume_per_day), Modifier.weight(1f), color = d.text,
                                fontSize = d.body, fontWeight = FontWeight.Bold)
                            MenuIcon("next", d.muted, Modifier.size(d.detailArrow))
                        }
                    }
                }
            }
            history?.let { id ->
                val events = if (id.isEmpty()) daily else groups[id].orEmpty()
                if (events.isNotEmpty()) {
                    val title = events.first().movement?.displayName() ?: gymString(R.string.record_volume_per_day)
                    var limit by remember(id, category) { mutableIntStateOf(40) }
                    EntryOptionSheet(title, { history = null }) {
                        events.take(limit).forEach { record ->
                            Row(Modifier.fillMaxWidth().padding(horizontal = d.inset, vertical = d.detailPadding),
                                horizontalArrangement = Arrangement.spacedBy(d.detailGap), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d.detailGap / 2)) {
                                    Text(recordLabel(record.kind, record, data), color = d.text, fontSize = d.body, fontWeight = FontWeight.SemiBold)
                                    Text(dateOrNull(record.date)?.statsDate(full = true) ?: record.date, color = d.muted, fontSize = d.axis)
                                }
                                val reps = record.kind == RecordKind.Repetitions
                                val number = if (reps) record.value.toInt().toString() else detailNumber(data.mass(record.value))
                                val suffix = if (reps) gymString(R.string.completed_rep_count, record.value.toInt()).removePrefix(number)
                                    else " ${data.unit}"
                                Text(buildAnnotatedString {
                                    append(number)
                                    withStyle(SpanStyle(color = d.lime)) { append(suffix) }
                                }, color = numberColor, fontSize = d.body, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (events.size > limit) TextButton(onClick = { limit += 40 }) { Text(gymString(R.string.earlier_records)) }
                    }
                }
            }
        }
    }
    DetailChoices(gymString(R.string.movement_category), labels, category,
        { showCategories = false }, visible = showCategories) { index ->
        category = index
        showCategories = false
        history = null
    }
}

@Composable
private fun recordLabel(kind: RecordKind, record: Achievement?, data: DetailData): String = when (kind) {
    RecordKind.DailyVolume -> gymString(R.string.record_volume_per_day)
    RecordKind.ExerciseVolume -> gymString(R.string.record_volume_per_exercise)
    RecordKind.MaximumWeight -> gymString(R.string.record_max_weight)
    RecordKind.EstimatedOneRm -> gymString(R.string.estimated_1rm)
    RecordKind.Repetitions -> record?.weightMg?.let {
        gymString(R.string.stats_record_reps_weight, detailNumber(data.mass(it / 1_000_000.0)), data.unit)
    } ?: gymString(R.string.stats_record_reps_short)
}
