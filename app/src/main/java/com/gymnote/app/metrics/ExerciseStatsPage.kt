package com.gymnote.app.metrics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.training.displayedExertion
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.history.HistoryDetail
import com.gymnote.app.history.historyOptions
import com.gymnote.app.training.ExercisePicker
import com.gymnote.app.training.ExerciseThumbnail
import com.gymnote.app.training.muscles
import com.gymnote.app.training.rememberExerciseVisuals
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

private val d = StatsDesign

private enum class ExerciseValue(val label: Int) {
    Maximum(R.string.record_max_weight), OneRm(R.string.estimated_1rm), Volume(R.string.stats_metric_volume),
    Sets(R.string.stats_metric_sets), Reps(R.string.stats_metric_reps);

    fun value(rows: List<Lift>, data: DetailData): Double? = when (this) {
        Maximum -> rows.mapNotNull { it.kg }.maxOrNull()?.let(data::mass)
        OneRm -> rows.mapNotNull { it.estimatedOneRm(data.formula) }
            .maxOrNull()?.let(data::mass)
        Volume -> data.mass(rows.sumOf { it.volume })
        Sets -> rows.size.toDouble()
        Reps -> rows.sumOf { (it.set.reps ?: 0).toLong() }.toDouble()
    }
}

@Composable
internal fun ExerciseStatsPage(
    db: GymDatabase, back: () -> Unit, onEnterWeight: (String) -> Unit, initialExerciseId: String? = null,
) {
    val data = rememberDetailData(db, includeUsage = true)
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(emptyList())
    val settings by remember(db) { db.dao().settings() }.collectAsStateWithLifecycle(emptyList())
    val eligible = remember(catalog, data.usage) {
        catalog.asSequence().filter { it.deletedAt == null && it.id in data.usage }.map { it.id }.toSet()
    }
    val firstExercise = remember(eligible, data.usage) {
        eligible.maxWithOrNull(compareBy<String> { data.usage.getValue(it).first }
            .thenBy { data.usage.getValue(it).second }.thenByDescending { it })
    }
    var chosen by rememberSaveable(initialExerciseId) { mutableStateOf(initialExerciseId) }
    val exerciseId = (chosen ?: data.prefs["statsLastExercise"])?.takeIf { it == initialExerciseId || it in eligible } ?: firstExercise
    val write = WriteAction()
    var picking by rememberSaveable { mutableStateOf(false) }
    var selectedHistory by rememberSaveable { mutableStateOf<String?>(null) }
    var rangeIndex by rememberSaveable { mutableIntStateOf(1) }
    var metricIndex by rememberSaveable { mutableIntStateOf(0) }
    var limit by rememberSaveable(exerciseId, rangeIndex) { mutableIntStateOf(3) }
    val scrollState = rememberScrollState()
    val selectedId = selectedHistory
    BackHandler(picking || selectedId != null) {
        if (picking) picking = false else selectedHistory = null
    }
    if (picking) {
        ExercisePicker(db, onBack = { picking = false }, single = true, allowCardioSelection = true,
            statisticsUsage = data.usage, onAdd = { ids ->
                val id = ids.single()
                chosen = id
                picking = false
                write { db.dao().save(Setting("statsLastExercise", id)) }
            })
        return
    }
    if (selectedId != null) {
        HistoryDetail(db, selectedId, settings.historyOptions(), { selectedHistory = null }, onEnterWeight = onEnterWeight)
        return
    }

    val movement = data.records.firstOrNull { it.movement.exerciseId == exerciseId }?.movement
    val exercise = catalog.firstOrNull { it.id == exerciseId && it.deletedAt == null }
    val visuals = rememberExerciseVisuals()
    val title = exercise?.displayName() ?: movement?.displayName() ?: gymString(R.string.stats_select_exercise)
    val partLabel = exercise?.primaryMuscle ?: movement?.primaryMuscle.orEmpty()
    val secondary = exercise?.secondaryMuscle ?: movement?.secondaryMuscle.orEmpty()
    val muscleLabel = (muscles(partLabel) + muscles(secondary)).distinct().joinToString(", ")
    val trend = ExerciseValue.entries[metricIndex]
    val trendUnit = when (trend) { ExerciseValue.Sets -> gymString(R.string.stats_count_sets)
        ExerciseValue.Reps -> gymString(R.string.stats_count_reps); else -> data.unit }
    val today = LocalDate.now()
    val rows = remember(data.records, exerciseId, rangeIndex, today) {
        data.records.filter { it.movement.exerciseId == exerciseId &&
            dateOrNull(it.workout.date)?.let { day -> RecentRange.entries[rangeIndex].contains(day, today) } == true }
    }
    val sessions = remember(rows) {
        rows.groupBy { it.workout.id }.values.sortedWith(compareBy<List<Lift>> { it.first().workout.date }
            .thenBy { it.first().workout.startedAt ?: it.first().workout.createdAt })
    }
    val points = remember(sessions, trend, data.unit, data.formula) {
        sessions.mapNotNull { session ->
            val workout = session.first().workout
            val date = dateOrNull(workout.date) ?: return@mapNotNull null
            val value = trend.value(session, data) ?: return@mapNotNull null
            val time = workout.startedAt?.let(Instant::ofEpochMilli)?.atZone(ZoneId.systemDefault())
                ?.takeIf { it.toLocalDate() == date }?.toLocalTime()?.toSecondOfDay()?.div(86400.0) ?: 0.0
            Measurement(date, value, date.toEpochDay() + time)
        }
    }
    Column(Modifier.fillMaxSize().background(d.background)) {
        DetailHeader(gymString(R.string.stats_exercise_detail), back)
        Column(Modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = d.inset,
            vertical = d.detailPadding), verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
            DetailCard(Modifier.fillMaxWidth().clickable(role = Role.Button) { picking = true }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d.detailPadding)) {
                    ExerciseThumbnail(exerciseId?.let(visuals::get), d.exerciseStatThumb)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d.detailGap / 2)) {
                        Text(title, color = d.text, fontSize = d.heading, fontWeight = FontWeight.Bold)
                        if (muscleLabel.isNotBlank()) Text(displayMuscles(muscleLabel), color = d.muted,
                            fontSize = d.axis, fontWeight = FontWeight.SemiBold)
                    }
                    DetailArrow()
                }
            }
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
                for ((i, range) in RecentRange.entries.withIndex()) {
                    Text(gymString(range.label), Modifier.weight(1f)
                        .selectable(i == rangeIndex, role = Role.RadioButton) { rangeIndex = i }
                        .padding(vertical = d.detailGap),
                        color = if (i == rangeIndex) d.lime else d.muted, fontSize = d.axis,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                }
            }
            StatsPlace(db, data)
            Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                    StatTile(gymString(R.string.record_max_weight), ExerciseValue.Maximum.value(rows, data)?.let(::detailNumber) ?: "—",
                        data.unit, Modifier.weight(1f))
                    StatTile(gymString(R.string.estimated_1rm), ExerciseValue.OneRm.value(rows, data)?.let(::detailNumber) ?: "—",
                        data.unit, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                    StatTile(gymString(R.string.training_volume), ExerciseValue.Volume.value(rows, data)?.takeIf { rows.isNotEmpty() }
                        ?.let(::detailNumber) ?: "—", data.unit, Modifier.weight(1f))
                    StatTile(gymString(R.string.workout_count), sessions.size.toString(), gymString(R.string.stats_count_workouts),
                        Modifier.weight(1f))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
                DetailHeading(gymString(R.string.stats_growth))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                    ExerciseValue.entries.forEachIndexed { index, item ->
                        val active = index == metricIndex
                        val label = gymString(when (item) {
                            ExerciseValue.Maximum -> R.string.actual_max
                            else -> item.label
                        })
                        Text(label, Modifier.background(if (active) d.lime.copy(alpha = .14f) else d.detailCard,
                            RoundedCornerShape(d.corner))
                            .selectable(active, role = Role.RadioButton) { metricIndex = index }.padding(d.detailGap),
                            color = if (active) d.lime else d.muted, fontSize = d.axis, fontWeight = FontWeight.SemiBold)
                    }
                }
                val latest = points.lastOrNull()
                val first = points.firstOrNull()
                DetailValue(latest?.value?.let(::detailNumber) ?: "—", trendUnit)
                if (points.size > 1 && first != null && latest != null && first.value > 0.0) {
                    val percent = (latest.value - first.value) * 100.0 / first.value
                    Text(gymString(R.string.stats_growth_change, detailNumber(abs(percent)),
                        gymString(when { percent > 0 -> R.string.stats_increase; percent < 0 -> R.string.stats_decrease
                            else -> R.string.stats_no_growth })),
                        color = when { percent > 0 -> d.green; percent < 0 -> d.red; else -> d.muted },
                        fontSize = d.axis, fontWeight = FontWeight.Bold)
                }
                MeasurementChart(points, d.lime, trendUnit)
                rows.mapNotNull { it.set.rpe }.takeIf { it.isNotEmpty() }?.let { values ->
                    val rir = data.prefs["useRir"] == "true"
                    LineItem(gymString(if (rir) R.string.avg_rir else R.string.avg_rpe),
                        displayedExertion(values.average(), rir).fmt())
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    DetailHeading(gymString(R.string.show_recent_exercise))
                    if (sessions.size > limit) TextButton(onClick = { limit += 10 }) {
                        Text(gymString(R.string.earlier_records), color = d.lime)
                    }
                }
                if (sessions.isEmpty()) Text(gymString(R.string.stats_choose_no_records), color = d.muted, fontSize = d.axis)
                sessions.asReversed().take(limit).forEach { session ->
                    val workout = session.first().workout
                    DetailCard(Modifier.fillMaxWidth().clickable(role = Role.Button) { selectedHistory = workout.id }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(dateOrNull(workout.date)?.statsDate(true) ?: workout.date,
                                color = d.text, fontSize = d.body, fontWeight = FontWeight.Bold)
                            MenuIcon("next", d.muted, Modifier.size(d.detailIcon))
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(d.detailPadding)) {
                            session.sortedWith(compareBy<Lift> { it.movement.position }.thenBy { it.set.position }).forEach { lift ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(d.exerciseSetDisk).background(d.lime.copy(alpha = .14f), CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        DetailValue(lift.kg?.let(data::mass)?.let(::detailNumber) ?: "—", ink = d.lime,
                                            size = d.body, center = true)
                                    }
                                    Text(gymString(R.string.completed_rep_count, lift.set.reps ?: 0), color = d.muted, fontSize = d.axis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
