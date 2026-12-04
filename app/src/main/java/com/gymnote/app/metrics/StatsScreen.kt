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
                LineItem(gymString(R.string.workout_count), "${sessions.size}회")
                LineItem(gymString(R.string.attendance), "${sessions.map { it.date }.distinct().size}일")
                LineItem(gymString(R.string.workout_duration), "${sessions.sumOf { it.elapsedMs } / 60000}분")
                LineItem(gymString(R.string.completed_sets_reps), "${rows.size}세트 · ${rows.sumOf { (it.set.reps ?: 0).toLong() }}회")
                val volume = rows.sumOf { it.volume }
                LineItem(gymString(R.string.training_volume), "${unitValue(volume).fmt()} $unit")
                if (prefs["comparePeriod"] != "false") period.preceding()?.let { previous ->
                    val prior = located.filter { it.workout.date in previous }.sumOf { it.volume }
                    LineItem(gymString(R.string.previous_volume), if (prior > 0) "${((volume / prior - 1) * 100).fmt()}%" else "비교 기록 없음")
                }
                val days = rows.groupBy { it.workout.date }.toSortedMap()
                Trend("날짜별 볼륨", days.map { it.key to unitValue(it.value.sumOf { lift -> lift.volume }) }, unit, true)
                if (sessions.isEmpty()) Hint(gymString(R.string.period_workouts_empty))
                HorizontalDivider()
                GoalSummary(db, compact = true)
            }
            "종목별" -> {
                val groups = rows.groupBy { it.key }
                var selected by remember { mutableStateOf("") }
                val key = selected.takeIf { it in groups } ?: groups.keys.firstOrNull()
                if (key == null) { Hint(gymString(R.string.period_sets_empty)); return@Page }
                Selector(gymString(R.string.movement_weight_mode), key, groups.map { it.key to "${it.value.first().movement.nameKo} · ${it.value.first().movement.weightMode}" }) { selected = it }
                val selectedRows = groups.getValue(key)
                val days = selectedRows.groupBy { it.workout.date }.toSortedMap()
                val max = selectedRows.mapNotNull { it.kg }.maxOrNull()
                val rm = selectedRows.mapNotNull { FitnessMath.oneRm(it.kg ?: 0.0, it.set.reps ?: 0, formula) }.maxOrNull()
                LineItem(gymString(R.string.actual_max), max?.let { "${unitValue(it).fmt()} $unit" } ?: "—")
                LineItem("예상 1RM · $formula", rm?.let { "${unitValue(it).fmt()} $unit" } ?: "—")
                LineItem(gymString(R.string.cumulative_volume), "${unitValue(selectedRows.sumOf { it.volume }).fmt()} $unit")
                LineItem(gymString(R.string.sets_reps), "${selectedRows.size}세트 · ${selectedRows.sumOf { it.set.reps ?: 0 }}회")
                LineItem(gymString(R.string.avg_rpe), selectedRows.mapNotNull { it.set.rpe }.takeIf { it.isNotEmpty() }?.average()?.fmt() ?: "—")
                Trend("최대 중량 추이", days.map { it.key to it.value.mapNotNull { row -> row.kg }.maxOrNull()?.let(unitValue) }, unit)
                Trend("세트 볼륨 합계", days.map { it.key to unitValue(it.value.sumOf { row -> row.volume }) }, unit, true)
            }
            "근육별" -> MuscleStats(rows, unit, prefs["includeSecondary"] != "false")
            "최고기록" -> {
                val records = remember(located, formula, period) { accomplishments(located, formula).filter { it.date in period } }
                var limit by remember(period, place) { mutableIntStateOf(40) }
                Label(gymString(R.string.pr_history))
                if (records.isEmpty()) Hint(gymString(R.string.no_pr_in_period))
                records.take(limit).forEach {
                    LineItem(it.name, if (it.unit == "kg") "${unitValue(it.value).fmt()} $unit" else "${it.value.fmt()} ${it.unit}")
                    Hint("${it.date} · ${it.metric}")
                    HorizontalDivider()
                }
                if (records.size > limit) TextButton(onClick = { limit += 40 }) { Text(gymString(R.string.earlier_records)) }
            }
        }
    }
}

@Composable
private fun MuscleStats(rows: List<Lift>, unit: String, secondary: Boolean) {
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
        if (days.size > 1) Slider(position, { position = it }, valueRange = 0f..days.lastIndex.toFloat(),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "사용 근육 조회 날짜" })
    }
    Choices(modes, selected) { mode = it }
    val groups = remember(rows, selected) {
        rows.flatMap { lift ->
            (if (selected == "주동근") lift.movement.primaryMuscle else lift.movement.secondaryMuscle)
                .split(',', '/', '·').map { it.trim() }.filter { it.isNotEmpty() }.distinct().map { it to lift }
        }.groupBy({ it.first }, { it.second }).toSortedMap()
    }
    if (groups.isEmpty()) { Hint(gymString(R.string.no_muscle_data)); return }
    val points = groups.map { it.key to it.value.size }
    if (points.size >= 3) {
        val accent = MaterialTheme.colorScheme.primary
        val grid = MaterialTheme.colorScheme.outlineVariant
        Canvas(Modifier.fillMaxWidth().height(164.dp).semantics { contentDescription = "근육별 세트 수 분포" }) {
            val radius = size.minDimension * .42f
            val peak = points.maxOf { it.second }.toFloat()
            fun vertex(i: Int, fraction: Float): Offset {
                val a = -PI / 2 + 2 * PI * i / points.size
                return center + Offset(cos(a).toFloat(), sin(a).toFloat()) * (radius * fraction)
            }
            val outer = Path()
            val data = Path()
            points.forEachIndexed { i, (_, n) ->
                val p = vertex(i, 1f)
                val v = vertex(i, n / peak)
                drawLine(grid, center, p)
                if (i == 0) { outer.moveTo(p.x,p.y); data.moveTo(v.x,v.y) }
                else { outer.lineTo(p.x,p.y); data.lineTo(v.x,v.y) }
            }
            outer.close(); data.close()
            drawPath(outer, grid, style = Stroke(1.dp.toPx()))
            drawPath(data, accent.copy(alpha = .25f))
            drawPath(data, accent, style = Stroke(2.dp.toPx()))
        }
    }
    groups.forEach { (muscle, list) ->
        LineItem(muscle, "${list.size}세트 · ${FitnessMath.display(list.sumOf { it.volume }, unit).fmt()} $unit")
        Hint("최근 운동 ${list.maxOf { it.workout.date }}")
    }
}
