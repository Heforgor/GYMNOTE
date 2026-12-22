package com.gymnote.app.metrics

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.training.displayedExertion
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.popupBackground
import com.gymnote.app.ui.weightModeLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val design = StatsDesign
internal const val GROWTH_WEEKS_KEY = "statsGrowthWeeks"

internal fun growthWeeksPreference(value: String?): Int =
    value?.toIntOrNull()?.takeIf { it in GrowthRules.weeks } ?: GrowthRules.weeks.first()

private val GrowthStatus.label get() = when (this) {
    GrowthStatus.Growing -> R.string.growth_growing
    GrowthStatus.Stable -> R.string.growth_stable
    GrowthStatus.Plateau -> R.string.growth_plateau
    GrowthStatus.Declining -> R.string.growth_declining
    GrowthStatus.Insufficient -> R.string.growth_insufficient
}

private val GrowthStatus.ink get() = when (this) {
    GrowthStatus.Growing -> design.green
    GrowthStatus.Stable, GrowthStatus.Insufficient -> design.muted
    GrowthStatus.Plateau -> design.yellow
    GrowthStatus.Declining -> design.red
}

@Composable
private fun rememberGrowthReports(
    db: GymDatabase, workouts: List<Workout>, items: List<WorkoutExercise>, sets: List<WorkoutSet>,
    options: Map<String, String>, today: LocalDate, weeks: Int,
): List<GrowthReport>? {
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(null)
    val snapshots by remember(db) { db.dao().growthGoalSnapshots() }.collectAsStateWithLifecycle(null)
    val place = options["statsPlace"].orEmpty()
    val scoped = options["prByGym"] != "false"
    val formula = options["formula"] ?: "Epley"
    return key(weeks) {
        val reports by produceState<List<GrowthReport>?>(null, workouts, items, sets, catalog, snapshots, place, scoped, formula, today) {
            val exercises = catalog ?: return@produceState
            val goals = snapshots ?: return@produceState
            value = withContext(Dispatchers.Default) {
                growthReports(workouts, items, sets, exercises, today.minusWeeks(weeks.toLong()), today,
                    place, scoped, formula, goals.associate { it.key to it.value })
            }
        }
        reports
    }
}

@Composable
internal fun ExerciseGrowthSummary(
    db: GymDatabase, workouts: List<Workout>, items: List<WorkoutExercise>, sets: List<WorkoutSet>,
    options: Map<String, String>, today: LocalDate, weeks: Int, open: () -> Unit,
) {
    val reports = rememberGrowthReports(db, workouts, items, sets, options, today, weeks)
    val pager = rememberPagerState { 2 }
    val counts = remember(reports) { reports?.groupingBy { it.status }?.eachCount() }
    var help by rememberSaveable { mutableStateOf(false) }
    val info = gymString(R.string.growth_help)
    DetailCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).heightIn(min = design.touch).clickable(role = Role.Button, onClick = open),
                verticalArrangement = Arrangement.Center) {
                DetailHeading(gymString(R.string.growth_title))
                GrowthHint(gymString(R.string.growth_subtitle, weeks))
            }
            GrowthHelpButton(info) { help = true }
            val navigation = gymString(R.string.growth_title)
            IconButton(onClick = open, modifier = Modifier.size(design.touch)) {
                MenuIcon("next", design.muted, Modifier.size(design.detailIcon).semantics { contentDescription = navigation })
            }
        }
        HorizontalPager(pager, modifier = Modifier.fillMaxWidth()) { page ->
            val statuses = if (page == 0) listOf(GrowthStatus.Growing, GrowthStatus.Plateau, GrowthStatus.Declining)
                else listOf(GrowthStatus.Stable, GrowthStatus.Insufficient, null)
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open)) {
                statuses.forEach { status ->
                    val ink = when (status) {
                        null -> design.text
                        GrowthStatus.Insufficient -> design.muted.copy(alpha = .78f)
                        else -> status.ink
                    }
                    val label = when (status) {
                        null -> R.string.growth_total
                        GrowthStatus.Declining -> R.string.growth_declining_short
                        else -> status.label
                    }
                    val count = if (status == null) reports?.size else counts?.getOrDefault(status, 0)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        DetailValue(count?.toString() ?: "—", ink = ink, center = true)
                        Text(gymString(label), color = ink, style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        StatsPagerDots(pager.currentPage, Modifier.align(Alignment.CenterHorizontally))
    }
    if (help) ExerciseGrowthHelp { help = false }
}

@Composable
internal fun ExerciseGrowthPage(
    db: GymDatabase, back: () -> Unit, weeks: Int, selectWeeks: (Int) -> Unit, exerciseStats: (String) -> Unit,
) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val items by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val gyms by remember(db) { dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    val prefs = settings(db)
    val unit = if (prefs["unit"] == "lb") "lb" else "kg"
    val today = LocalDate.now()
    var filter by rememberSaveable { mutableStateOf<GrowthStatus?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var help by rememberSaveable { mutableStateOf(false) }
    val reports = rememberGrowthReports(db, workouts, items, sets, prefs, today, weeks)
    val listState = rememberLazyListState()
    val close: () -> Unit = { if (selected != null) selected = null else back() }
    BackHandler(selected != null, close)
    val chosen = reports?.firstOrNull { it.latest.movement.exerciseId == selected }
    Column(Modifier.fillMaxSize().background(design.background)) {
        DetailHeader(chosen?.latest?.movement?.displayName() ?: gymString(R.string.growth_title), close) {
            GrowthHelpButton(gymString(R.string.growth_help)) { help = true }
        }
        if (chosen != null) {
            GrowthExerciseDetail(chosen, unit, prefs["useRir"] == "true", weeks) {
                exerciseStats(chosen.latest.movement.exerciseId)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(design.inset),
                verticalArrangement = Arrangement.spacedBy(design.detailGap)) {
                item {
                    val ranges = GrowthRules.weeks.map { gymString(R.string.growth_weeks, it) }
                    Choices(ranges, gymString(R.string.growth_weeks, weeks)) { selectWeeks(GrowthRules.weeks[ranges.indexOf(it)]) }
                    StatsPlace(db, DetailData(emptyList(), emptyList(), gyms, prefs))
                }
                item {
                    val statuses = listOf(null) + GrowthStatus.entries
                    val labels = statuses.map { gymString(it?.label ?: R.string.all) }
                    Choices(labels, gymString(filter?.label ?: R.string.all)) { filter = statuses[labels.indexOf(it)] }
                    GrowthHint(gymString(R.string.growth_range, gymString(R.string.growth_weeks, weeks)))
                }
                val shown = reports.orEmpty().filter { filter == null || it.status == filter }
                if (reports == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                else if (shown.isEmpty()) item { GrowthHint(gymString(R.string.growth_empty)) }
                items(shown, key = { it.latest.movement.exerciseId }) { report ->
                    val movement = report.latest.movement
                    DetailCard(Modifier.fillMaxWidth().clickable(role = Role.Button) { selected = movement.exerciseId }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(movement.displayName(), Modifier.weight(1f), color = design.text,
                                fontWeight = FontWeight.SemiBold)
                            Text(gymString(report.status.label), color = report.status.ink, style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.width(design.detailGap))
                            MenuIcon("next", design.muted, Modifier.size(design.detailArrow))
                        }
                        GrowthHint(recentLabel(report.latest, unit))
                        val place = gyms.firstOrNull { it.id == report.latest.workout.gymId }?.name
                        if (prefs["prByGym"] != "false" && place != null) GrowthHint(place)
                    }
                }
            }
        }
    }
    if (help) ExerciseGrowthHelp { help = false }
}

@Composable
private fun recentLabel(session: GrowthSession, unit: String): String = gymString(R.string.growth_recent, session.date.toString(),
    "${detailNumber(FitnessMath.display(session.load, unit))} $unit", session.peakReps)

@Composable
private fun GrowthExerciseDetail(
    report: GrowthReport, unit: String, initialRir: Boolean, weeks: Int, exerciseStats: () -> Unit,
) {
    var metric by rememberSaveable(report.latest.movement.exerciseId) { mutableStateOf(GrowthMetric.Load) }
    var rir by rememberSaveable(report.latest.movement.exerciseId, initialRir) { mutableStateOf(initialRir) }
    val mode = report.latest.movement.weightMode
    val comparable = report.comparable
    val metricLabels = GrowthMetric.entries.map { item -> growthMetricLabel(item, mode, rir) }
    val days = remember(report, metric, unit, rir) {
        val values = report.values(metric)
        val dayCount = values.groupingBy { it.first }.eachCount()
        val indices = mutableMapOf<LocalDate, Int>()
        values.map { (date, value) ->
            val position = indices.getOrDefault(date, 0)
            indices[date] = position + 1
            val display = when (metric) {
                GrowthMetric.Load, GrowthMetric.Estimate, GrowthMetric.Volume -> FitnessMath.display(value, unit)
                GrowthMetric.Effort -> displayedExertion(value, rir)
                else -> value
            }
            Measurement(date, display, date.toEpochDay() + position.toDouble() / dayCount.getValue(date))
        }
    }
    val chartUnit = when (metric) {
        GrowthMetric.Load, GrowthMetric.Estimate, GrowthMetric.Volume -> unit
        GrowthMetric.Reps -> gymString(R.string.reps_short)
        GrowthMetric.Sets -> gymString(R.string.set)
        GrowthMetric.Effort -> if (rir) "RIR" else "RPE"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(design.inset),
        verticalArrangement = Arrangement.spacedBy(design.chartGap)) {
        DetailCard(Modifier.fillMaxWidth()) {
            Text(gymString(report.status.label), color = report.status.ink, fontWeight = FontWeight.Bold)
            GrowthHint(recentLabel(report.latest, unit))
            if (mode != "external") GrowthHint(weightModeLabel(mode))
            GrowthHint(gymString(R.string.growth_range, gymString(R.string.growth_weeks, weeks)))
            GrowthHint(gymString(R.string.growth_sample, comparable.size, report.sessionCount))
            GrowthHint(when (report.status) {
                GrowthStatus.Growing -> gymString(R.string.growth_decision_growing)
                GrowthStatus.Stable -> gymString(R.string.growth_decision_stable)
                GrowthStatus.Plateau -> gymString(R.string.growth_decision_plateau, GrowthRules.plateauDays, GrowthRules.plateauSessions)
                GrowthStatus.Declining -> gymString(R.string.growth_decision_declining)
                GrowthStatus.Insufficient -> gymString(R.string.growth_decision_insufficient)
            })
            if (report.conditionsChanged) GrowthHint(gymString(R.string.growth_changed))
            for ((measure, direction) in report.trends) {
                if (direction !in listOf(-1, 1)) continue
                GrowthHint(when {
                    measure == GrowthMetric.Effort -> gymString(if (direction > 0) R.string.growth_effort_better else R.string.growth_effort_worse)
                    measure == GrowthMetric.Reps -> gymString(if (direction > 0) R.string.growth_rep_trend_up else R.string.growth_rep_trend_down)
                    measure == GrowthMetric.Load && mode == "assisted" -> gymString(if (direction > 0) R.string.growth_assist_up else R.string.growth_assist_down)
                    else -> gymString(if (direction > 0) R.string.growth_trend_up else R.string.growth_trend_down,
                        growthMetricLabel(measure, mode, rir))
                })
            }
            report.previous?.let { GrowthHint(gymString(R.string.growth_work_change, workingLabel(it, unit), workingLabel(report.latest, unit))) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(design.detailGap)) {
            DetailHeading(gymString(R.string.stats_growth))
            Choices(metricLabels, metricLabels[metric.ordinal]) { metric = GrowthMetric.entries[metricLabels.indexOf(it)] }
            if (metric == GrowthMetric.Effort) Choices(listOf("RPE", "RIR"), if (rir) "RIR" else "RPE") { rir = it == "RIR" }
            when (metric) {
                GrowthMetric.Reps -> report.repLoad?.let {
                    GrowthHint(gymString(R.string.growth_rep_at_load, "${detailNumber(FitnessMath.display(it / 1_000_000.0, unit))} $unit"))
                }
                GrowthMetric.Effort -> report.effortLoad?.let { (mg, reps) ->
                    GrowthHint(gymString(R.string.growth_effort_at_load, "${detailNumber(FitnessMath.display(mg / 1_000_000.0, unit))} $unit",
                        reps, chartUnit))
                }
                else -> Unit
            }
            MeasurementChart(days, design.lime, chartUnit)
        }
        TextButton(onClick = exerciseStats) { Text(gymString(R.string.stats_exercise_detail), color = design.lime) }
    }
}

@Composable
private fun workingLabel(session: GrowthSession, unit: String): String =
    gymString(R.string.growth_working_count, session.sets.size) +
        (session.volume?.let { " · ${detailNumber(FitnessMath.display(it, unit))} $unit" } ?: "")

@Composable
private fun growthMetricLabel(metric: GrowthMetric, mode: String, rir: Boolean): String = when (metric) {
    GrowthMetric.Load -> gymString(when (mode) {
        "assisted" -> R.string.growth_least_assist
        "bodyweight" -> R.string.growth_added_load
        else -> R.string.growth_best_load
    })
    GrowthMetric.Reps -> gymString(R.string.growth_same_load)
    GrowthMetric.Estimate -> gymString(R.string.estimated_1rm)
    GrowthMetric.Effort -> if (rir) "RIR" else "RPE"
    GrowthMetric.Sets -> gymString(R.string.stats_metric_sets)
    GrowthMetric.Volume -> gymString(R.string.stats_metric_volume)
}

@Composable
private fun GrowthHelpButton(label: String, open: () -> Unit) {
    IconButton(onClick = open, modifier = Modifier.size(design.touch)) {
        MenuIcon("info", design.muted, Modifier.size(design.detailIcon).semantics { contentDescription = label })
    }
}

@Composable
private fun GrowthHint(text: String) {
    Text(text, color = design.muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ExerciseGrowthHelp(close: () -> Unit) {
    AlertDialog(onDismissRequest = close, containerColor = popupBackground(MaterialTheme.colorScheme.surfaceContainerHigh),
        title = { Text(gymString(R.string.growth_help)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (status in GrowthStatus.entries) {
                    val reason = when (status) {
                        GrowthStatus.Growing -> gymString(R.string.growth_decision_growing)
                        GrowthStatus.Stable -> gymString(R.string.growth_decision_stable)
                        GrowthStatus.Plateau -> gymString(R.string.growth_decision_plateau, GrowthRules.plateauDays, GrowthRules.plateauSessions)
                        GrowthStatus.Declining -> gymString(R.string.growth_decision_declining)
                        GrowthStatus.Insufficient -> gymString(R.string.growth_decision_insufficient)
                    }
                    Text(gymString(status.label), fontWeight = FontWeight.SemiBold)
                    Text(reason, style = MaterialTheme.typography.bodySmall)
                }
                Text(gymString(R.string.growth_rules, GrowthRules.phaseSessions, detailNumber(GrowthRules.loadChange * 100),
                    detailNumber(GrowthRules.estimateChange * 100), detailNumber(GrowthRules.minimumKgChange)),
                    style = MaterialTheme.typography.bodySmall)
                Text(gymString(R.string.growth_plateau_rule, GrowthRules.plateauDays, GrowthRules.plateauSessions),
                    style = MaterialTheme.typography.bodySmall)
                Text(gymString(R.string.growth_formula, GrowthRules.estimateMaxReps, GrowthRules.estimateMinRpe.toInt()),
                    style = MaterialTheme.typography.bodySmall)
                Text(gymString(R.string.growth_limits), style = MaterialTheme.typography.bodySmall)
                Text(gymString(R.string.growth_sources), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall)
            }
        }, confirmButton = { TextButton(onClick = close) { Text(gymString(R.string.close)) } })
}
