package com.gymnote.app.metrics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.ui.weightModeLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.training.MuscleMap
import com.gymnote.app.training.muscles
import kotlin.math.*

@Composable
fun StatsScreen(db: GymDatabase) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsState(emptyList())
    val moves by remember(db) { dao.instances() }.collectAsState(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsState(emptyList())
    val gyms by remember(db) { dao.gyms() }.collectAsState(emptyList())
    val prefs = settings(db)
    val save = WriteAction()
    val sub = prefs["statsTab"] ?: "종합"
    val place = prefs["statsPlace"] ?: ""
    val unit = prefs["unit"] ?: "kg"
    val formula = prefs["formula"] ?: "Epley"
    val all = remember(workouts, moves, sets, prefs["includeWarmup"], prefs["includeDrop"]) {
        lifts(workouts, moves, sets, prefs["includeWarmup"] == "true", prefs["includeDrop"] != "false")
    }
    Page {
        Heading(gymString(R.string.statistics))
        Choices(listOf("종합", "종목별", "근육별", "최고기록"), sub) { save { dao.save(Setting("statsTab", it)) } }
        val period = PeriodControl(db, prefs, "stats", "이번 주")
        if (gyms.isNotEmpty()) Selector(gymString(R.string.gym), place, listOf("" to gymString(R.string.all_gyms)) + gyms.map { it.id to it.name }) {
            save { dao.save(Setting("statsPlace", it)) }
        }
        val located = remember(all, place) { all.filter { place.isEmpty() || it.workout.gymId == place } }
        val rows = remember(located, period) { located.filter { it.workout.date in period } }
        val sessions = remember(workouts, period, place) { workouts.filter {
            it.status == "FINISHED" && it.deletedAt == null && it.date in period && (place.isEmpty() || it.gymId == place)
        } }
        val unitValue = { kg: Double -> FitnessMath.display(kg, unit) }
        when (sub) {
            "종합" -> {
                Label(gymString(R.string.workout_summary))
                LineItem(gymString(R.string.workout_count), gymString(R.string.session_count, sessions.size))
                LineItem(gymString(R.string.attendance), gymString(R.string.interval_days, sessions.map { it.date }.distinct().size))
                LineItem(gymString(R.string.workout_duration), gymString(R.string.minute_count, sessions.sumOf { it.elapsedMs } / 60_000))
                LineItem(gymString(R.string.completed_sets_reps), gymString(R.string.completed_set_rep_count, rows.size, rows.sumOf { (it.set.reps ?: 0).toLong() }))
                val volume = rows.sumOf { it.volume }
                LineItem(gymString(R.string.training_volume), "${unitValue(volume).fmt()} $unit")
                if (prefs[SHOW_WORKOUT_ENERGY] != "false") {
                    val estimator = rememberWorkoutEnergyEstimator(db)
                    val energy = remember(sessions, estimator) { sessions.mapNotNull(estimator::estimate) }
                    val kcal = energy.takeIf { it.isNotEmpty() }?.sum()?.takeIf(Double::isFinite)
                    LineItem(gymString(R.string.estimated_energy), workoutEnergyLabel(kcal))
                    if (energy.isNotEmpty() && energy.size < sessions.size) {
                        Hint(gymString(R.string.energy_coverage, energy.size, sessions.size))
                    }
                    WorkoutEnergyMethod()
                }
                if (prefs["comparePeriod"] != "false") period.preceding()?.let { previous ->
                    val prior = located.filter { it.workout.date in previous }.sumOf { it.volume }
                    LineItem(gymString(R.string.previous_volume), if (prior > 0) "${((volume / prior - 1) * 100).fmt()}%" else gymString(R.string.compare_record_missing))
                }
                val days = rows.groupBy { it.workout.date }.toSortedMap()
                Trend(gymString(R.string.trend_daily_volume), days.map { it.key to unitValue(it.value.sumOf { lift -> lift.volume }) }, unit, true)
                if (sessions.isEmpty()) Hint(gymString(R.string.period_workouts_empty))
                HorizontalDivider()
                GoalSummary(db, compact = true)
            }
            "종목별" -> {
                val groups = rows.groupBy { it.key }
                var selected by remember { mutableStateOf("") }
                val key = selected.takeIf { it in groups } ?: groups.keys.firstOrNull()
                if (key == null) { Hint(gymString(R.string.period_sets_empty)); return@Page }
                Selector(gymString(R.string.movement_weight_mode), key, groups.map { (id, lifts) ->
                    val movement = lifts.first().movement
                    id to "${movement.displayName()} · ${weightModeLabel(movement.weightMode)}"
                }) { selected = it }
                val selectedRows = groups.getValue(key)
                val days = selectedRows.groupBy { it.workout.date }.toSortedMap()
                val max = selectedRows.mapNotNull { it.kg }.maxOrNull()
                val rm = selectedRows.mapNotNull { FitnessMath.oneRm(it.kg ?: 0.0, it.set.reps ?: 0, formula) }.maxOrNull()
                LineItem(gymString(R.string.actual_max), max?.let { "${unitValue(it).fmt()} $unit" } ?: "—")
                LineItem(gymString(R.string.estimate_with_formula, formula), rm?.let { "${unitValue(it).fmt()} $unit" } ?: "—")
                LineItem(gymString(R.string.cumulative_volume), "${unitValue(selectedRows.sumOf { it.volume }).fmt()} $unit")
                LineItem(gymString(R.string.sets_reps), gymString(R.string.completed_set_rep_count, selectedRows.size, selectedRows.sumOf { (it.set.reps ?: 0).toLong() }))
                LineItem(gymString(R.string.avg_rpe), selectedRows.mapNotNull { it.set.rpe }.takeIf { it.isNotEmpty() }?.average()?.fmt() ?: "—")
                Trend(gymString(R.string.trend_max_weight), days.map { it.key to it.value.mapNotNull { row -> row.kg }.maxOrNull()?.let(unitValue) }, unit)
                Trend(gymString(R.string.trend_set_volume), days.map { it.key to unitValue(it.value.sumOf { row -> row.volume }) }, unit, true)
            }
            "근육별" -> {
                val previous = period.preceding()?.takeIf { prefs["comparePeriod"] != "false" }
                val priorRows = remember(located, previous) {
                    previous?.let { range -> located.filter { it.workout.date in range } }.orEmpty()
                }
                MuscleStats(rows, priorRows, unit, prefs["includeSecondary"] != "false")
                if (prefs[SHOW_MUSCLE_RECOVERY] != "false") {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    MuscleRecoveryPanel(located, prefs)
                }
            }
            "최고기록" -> {
                val records = remember(located, formula, period) { accomplishments(located, formula).filter { it.date in period } }
                var limit by remember(period, place) { mutableIntStateOf(40) }
                Label(gymString(R.string.pr_history))
                if (records.isEmpty()) Hint(gymString(R.string.no_pr_in_period))
                records.take(limit).forEach {
                    val repetitions = it.kind == RecordKind.Repetitions
                    val value = if (repetitions) gymString(R.string.completed_rep_count, it.value.toInt())
                        else "${unitValue(it.value).fmt()} $unit"
                    LineItem(it.movement?.displayName() ?: gymString(R.string.all), value)
                    val metric = when (it.kind) {
                        RecordKind.DailyVolume -> gymString(R.string.record_volume_per_day)
                        RecordKind.ExerciseVolume -> gymString(R.string.record_volume_per_exercise)
                        RecordKind.MaximumWeight -> gymString(R.string.record_max_weight)
                        RecordKind.EstimatedOneRm -> gymString(R.string.estimated_1rm)
                        RecordKind.Repetitions -> gymString(R.string.record_reps_at_weight,
                            unitValue(requireNotNull(it.weightMg) / 1_000_000.0).fmt(3), unit)
                    }
                    Hint("${it.date} · $metric")
                    HorizontalDivider()
                }
                if (records.size > limit) TextButton(onClick = { limit += 40 }) { Text(gymString(R.string.earlier_records)) }
            }
        }
    }
}

@Composable
private fun MuscleStats(rows: List<Lift>, priorRows: List<Lift>, unit: String, secondary: Boolean) {
    var mode by remember { mutableStateOf("주동근") }
    val modes = if (secondary) listOf("주동근", "보조근") else listOf("주동근")
    val selected = mode.takeIf { it in modes } ?: "주동근"
    val days = remember(rows) { rows.map { it.workout.date }.distinct().sorted() }
    var position by remember(days) { mutableFloatStateOf(days.lastIndex.coerceAtLeast(0).toFloat()) }
    val day = days.getOrNull(position.roundToInt())
    if (day != null) {
        val daily = rows.filter { it.workout.date == day }
        val prime = daily.flatMap { muscles(it.movement.primaryMuscle) }.toSet()
        val assist = if (secondary) daily.flatMap { muscles(it.movement.secondaryMuscle) }.toSet() else emptySet()
        Label(gymString(R.string.muscles_by_date))
        MuscleMap(prime, assist)
        Hint(day)
        val dateDescription = gymString(R.string.muscle_summary_date)
        if (days.size > 1) Slider(position, { position = it }, valueRange = 0f..days.lastIndex.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = dateDescription })
    }
    Choices(modes, selected) { mode = it }
    val groups = remember(rows, selected) { muscleGroups(rows, selected == "주동근") }
    val priorGroups = remember(priorRows, selected) { muscleGroups(priorRows, selected == "주동근") }
    if (groups.isEmpty()) { Hint(gymString(R.string.no_muscle_data)); return }
    val axes = (groups.keys + priorGroups.keys).sorted()
    if (axes.size >= 3) {
        val accent = MaterialTheme.colorScheme.primary
        val priorColor = MaterialTheme.colorScheme.tertiary
        val grid = MaterialTheme.colorScheme.outlineVariant
        val distribution = gymString(R.string.muscle_set_distribution)
        if (priorGroups.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(gymString(R.string.current_period), color = accent, style = MaterialTheme.typography.labelSmall)
                Text(gymString(R.string.comparison_period), color = priorColor, style = MaterialTheme.typography.labelSmall)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(164.dp).semantics { contentDescription = distribution }) {
            val radius = size.minDimension * .42f
            val peak = (groups.values + priorGroups.values).maxOf { it.size }.toFloat()
            fun vertex(i: Int, fraction: Float): Offset {
                val a = -PI / 2 + 2 * PI * i / axes.size
                return center + Offset(cos(a).toFloat(), sin(a).toFloat()) * (radius * fraction)
            }
            val outer = Path()
            val data = Path()
            val prior = Path()
            axes.forEachIndexed { i, muscle ->
                val p = vertex(i, 1f)
                val v = vertex(i, (groups[muscle]?.size ?: 0) / peak)
                val old = vertex(i, (priorGroups[muscle]?.size ?: 0) / peak)
                drawLine(grid, center, p)
                if (i == 0) { outer.moveTo(p.x,p.y); data.moveTo(v.x,v.y); prior.moveTo(old.x,old.y) }
                else { outer.lineTo(p.x,p.y); data.lineTo(v.x,v.y); prior.lineTo(old.x,old.y) }
            }
            outer.close(); data.close(); prior.close()
            drawPath(outer, grid, style = Stroke(1.dp.toPx()))
            drawPath(data, accent.copy(alpha = .25f))
            drawPath(data, accent, style = Stroke(2.dp.toPx()))
            if (priorGroups.isNotEmpty()) drawPath(prior, priorColor, style = Stroke(1.5.dp.toPx()))
        }
    }
    groups.forEach { (muscle, list) ->
        LineItem(optionLabel(muscle), gymString(R.string.muscle_volume_summary, list.size,
            FitnessMath.display(list.sumOf { it.volume }, unit).fmt(), unit))
        Hint(gymString(R.string.last_workout_date, list.maxOf { it.workout.date }))
        priorGroups[muscle]?.let { earlier ->
            Hint(gymString(R.string.previous_muscle_totals, earlier.size,
                FitnessMath.display(earlier.sumOf { it.volume }, unit).fmt(), unit))
        }
    }
}

private fun muscleGroups(rows: List<Lift>, primary: Boolean): Map<String, List<Lift>> =
    rows.flatMap { lift ->
        muscles(if (primary) lift.movement.primaryMuscle else lift.movement.secondaryMuscle)
            .distinct().map { it to lift }
    }.groupBy({ it.first }, { it.second }).toSortedMap()
