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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.ui.weightModeLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.training.WorkoutAnatomy
import com.gymnote.app.training.WorkoutDesign
import com.gymnote.app.training.workoutMuscleLoads
import com.gymnote.app.training.muscles
import kotlin.math.*

@Composable
internal fun MuscleStats(rows: List<Lift>, priorRows: List<Lift>, unit: String, secondary: Boolean) {
    var mode by remember { mutableStateOf("주동근") }
    val modes = if (secondary) listOf("주동근", "보조근") else listOf("주동근")
    val selected = mode.takeIf { it in modes } ?: "주동근"
    val days = remember(rows) { rows.map { it.workout.date }.distinct().sorted() }
    var position by remember(days) { mutableFloatStateOf(0f) }
    val day = days.getOrNull(position.roundToInt() - 1)
    if (rows.isNotEmpty()) {
        val mapRows = remember(rows, day) { if (day == null) rows else rows.filter { it.workout.date == day } }
        val loads = remember(mapRows, secondary) {
            val items = mapRows.distinctBy { it.movement.id }.map {
                if (secondary) it.movement else it.movement.copy(secondaryMuscle = "")
            }
            workoutMuscleLoads(items, mapRows.groupBy({ it.movement.id }, { it.set }))
        }
        Label(gymString(if (day == null) R.string.history_period_muscles else R.string.muscles_by_date))
        WorkoutAnatomy(loads, height = WorkoutDesign.compactBodyHeight, showNote = false)
        val selectedDate = day ?: gymString(R.string.all)
        Hint(selectedDate)
        val dateDescription = gymString(R.string.muscle_summary_date)
        if (days.isNotEmpty()) Slider(position, { position = it }, valueRange = 0f..days.size.toFloat(),
            steps = (days.size - 1).coerceAtLeast(0), modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = dateDescription
                stateDescription = selectedDate
            })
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
