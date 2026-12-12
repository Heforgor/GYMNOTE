package com.gymnote.app.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.data.holdMillis
import com.gymnote.app.data.isTimedHold
import com.gymnote.app.metrics.WorkoutEnergyMethod
import com.gymnote.app.metrics.fmt
import com.gymnote.app.metrics.rememberWorkoutEnergyEstimator
import com.gymnote.app.training.ExerciseThumbnail
import com.gymnote.app.training.ExerciseVisualPreview
import com.gymnote.app.training.Options
import com.gymnote.app.training.WorkoutAnatomy
import com.gymnote.app.training.WorkoutDesign
import com.gymnote.app.training.rememberExerciseVisuals
import com.gymnote.app.training.workoutMuscleLoads
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val d = WorkoutDesign

@Composable
internal fun HistoryDetail(
    db: GymDatabase, workoutId: String, options: HistoryOptions, onBack: () -> Unit, onMore: (() -> Unit)? = null,
    onEnterWeight: (String) -> Unit = {},
) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val record by remember(db, workoutId) { dao.observeWorkoutDetail(workoutId) }.collectAsStateWithLifecycle(null)
    val workout = record?.workout
    val index = remember(workouts, workout, workoutId) {
        (workouts.filter { it.id != workoutId && it.status == "FINISHED" && it.deletedAt == null } + listOfNotNull(workout))
            .sortedWith(compareBy<Workout> { it.date }.thenBy { it.startedAt ?: it.createdAt }.thenBy { it.id })
            .indexOfFirst { it.id == workoutId }
    }
    val energy = if (options.showWorkoutEnergy) rememberWorkoutEnergyEstimator(db) else null
    val kcal = workout?.let { energy?.estimate(it) }
    val items = remember(record) {
        record?.exercises.orEmpty().map { it.exercise }
            .sortedWith(compareBy<WorkoutExercise> { it.position }.thenBy { it.id })
    }
    val actualSets = remember(record) {
        record?.exercises.orEmpty().associate { entry ->
            entry.exercise.id to entry.sets.filter { it.done }
                .sortedWith(compareBy<WorkoutSet> { it.position }.thenBy { it.id })
        }
    }
    val recordedSets = remember(actualSets, options) { actualSets.values.flatten().filter(options::includes) }
    val recordedByExercise = remember(recordedSets) { recordedSets.groupBy { it.instanceId } }
    val loads = remember(items, actualSets) { workoutMuscleLoads(items, actualSets) }
    val visuals = rememberExerciseVisuals()
    var previewId by remember(workoutId) { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(d.background)) {
        Box(Modifier.fillMaxWidth().heightIn(min = d.historyHeaderHeight), contentAlignment = Alignment.Center) {
            Box(Modifier.align(Alignment.CenterStart)) {
                HistoryIconButton("back", gymString(R.string.back), d.text, onBack)
            }
            Column(Modifier.padding(horizontal = d.touchSize), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(workout?.title ?: gymString(R.string.workout_details), color = d.text,
                    fontWeight = FontWeight.Bold, fontSize = d.historyRowTitle, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (workout != null) Text(workout.date.replace('-', '.'), color = d.muted, fontSize = d.historyRowMeta)
            }
            if (onMore != null) Box(Modifier.align(Alignment.CenterEnd)) {
                HistoryIconButton("more", gymString(R.string.more), d.muted, onMore)
            }
        }
        if (workout != null) BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val anatomyHeight = (this.maxWidth * d.historyDetailBodyFraction).coerceAtMost(d.historyDetailBodyMax)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = d.inset)) {
                item {
                    WorkoutAnatomy(loads, height = anatomyHeight, gap = d.historyDetailBodyGap, showNote = false)
                    val volume = recordedSets.sumOf { (it.weightMg ?: 0L) * (it.reps ?: 0).toDouble() }.toLong()
                    Column(Modifier.fillMaxWidth().padding(horizontal = d.historyInset)) {
                        Row(Modifier.fillMaxWidth()) {
                            HistoryMetric(gymString(R.string.history_cumulative_workouts), (index + 1).toString(),
                                gymString(R.string.history_workouts_unit))
                            HistoryMetric(gymString(R.string.rating), "—", stars = workout.rating)
                            if (options.showWorkoutEnergy) HistoryMetric(gymString(R.string.estimated_energy_short), kcal?.fmt() ?: "—", if (kcal != null) "KCAL" else "")
                            HistoryMetric(gymString(R.string.history_total_duration), (workout.elapsedMs / 60_000).toString(),
                                gymString(R.string.history_duration_unit))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            HistoryMetric(gymString(R.string.training_volume), compactWeight(volume, options.unit), options.unit)
                            HistoryMetric(gymString(R.string.history_exercise_count), items.size.toString())
                            HistoryMetric(gymString(R.string.completed_sets), recordedSets.size.toString(), gymString(R.string.history_sets_unit))
                            HistoryMetric(gymString(R.string.history_total_reps), recordedSets.sumOf { (it.reps ?: 0).toLong() }.toString(),
                                gymString(R.string.history_count_unit))
                        }
                    }
                }
                items(items, key = { it.id }) { exercise ->
                    val exerciseSets = recordedByExercise[exercise.id].orEmpty().sortedBy { it.position }
                    HistoryExerciseRecord(exercise, exerciseSets, options, thumbnail = {
                        ExerciseThumbnail(visuals[exercise.exerciseId], d.historyDetailThumb,
                            modifier = Modifier.clickable(role = Role.Button,
                                onClickLabel = gymString(R.string.exercise_visual)) { previewId = exercise.id })
                    })
                }
                if (workout.memo.isNotBlank() || options.showWorkoutEnergy) item {
                    Column(Modifier.fillMaxWidth().padding(d.historyInset)) {
                        HorizontalDivider(color = d.completionBorder)
                        if (workout.memo.isNotBlank()) Text(workout.memo, Modifier.padding(vertical = d.historyInset), color = d.text)
                        if (options.showWorkoutEnergy) {
                            if (kcal == null && energy?.hasWeightOnOrBefore(workout.date) == false) {
                                Text(gymString(R.string.history_weight_required), Modifier.padding(top = d.historyInset),
                                    color = d.muted, fontSize = d.historyRowMeta)
                                TextButton(onClick = { onEnterWeight(workout.date) }) {
                                    Text(gymString(R.string.history_enter_weight), color = d.accent)
                                }
                            }
                            WorkoutEnergyMethod()
                        }
                    }
                }
            }
        }
    }
    items.firstOrNull { it.id == previewId }?.let { exercise ->
        Options(exercise.displayName(), { previewId = null }) {
            ExerciseVisualPreview(visuals[exercise.exerciseId], exercise.exerciseId, exercise.displayName())
        }
    }
}

@Composable
private fun RowScope.HistoryMetric(label: String, value: String, unit: String = "", stars: Int? = null) {
    Column(Modifier.weight(1f).heightIn(min = d.historyDetailMetricHeight).padding(horizontal = d.historyDot / 2),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.fillMaxWidth().heightIn(min = d.historyDetailSet), contentAlignment = Alignment.Center) {
            val rating = stars?.takeIf { it in 1..5 }
            if (rating != null) {
                val description = gymString(R.string.completion_rating_label, rating)
                Column(Modifier.semantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val rows = if (rating <= 3) listOf(1, rating - 1) else listOf(2, rating - 2)
                    rows.filter { it > 0 }.forEach { count ->
                        Row(horizontalArrangement = Arrangement.spacedBy(d.historyDot / 2)) {
                            repeat(count) { HistoryStar() }
                        }
                    }
                }
            } else {
                HistoryMetricValue(value, unit)
            }
        }
        Text(label, color = d.muted, fontSize = d.historyDetailLabel, textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}

@Composable
private fun HistoryMetricValue(value: String, unit: String) {
    val measure = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val available = with(LocalDensity.current) { this@BoxWithConstraints.maxWidth.roundToPx() }
        val fitted = remember(value, unit, available, measure, style) {
            var number = d.historyDetailMetricText
            fun line() = buildAnnotatedString {
                withStyle(SpanStyle(color = d.text, fontSize = number)) { append(value) }
                if (unit.isNotEmpty()) withStyle(SpanStyle(color = d.accent,
                    fontSize = number * d.historyDetailUnitFraction, fontWeight = FontWeight.Bold)) {
                    append(" ")
                    append(unit)
                }
            }
            var valueLine = line()
            while (number.value > d.historyDetailMetricMin.value &&
                measure.measure(valueLine, style, softWrap = false, maxLines = 1).size.width > available) {
                number = (number.value - 1).sp
                valueLine = line()
            }
            valueLine
        }
        Text(fitted, style = style, maxLines = 1, softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()))
    }
}

@Composable
private fun HistoryStar() {
    Canvas(Modifier.size(d.historyDetailStar)) {
        val star = Path()
        repeat(10) { index ->
            val angle = index * PI / 5 - PI / 2
            val radius = size.minDimension * if (index % 2 == 0) .44f else .22f
            val x = center.x + radius * cos(angle).toFloat()
            val y = center.y + radius * sin(angle).toFloat()
            if (index == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        drawPath(star, d.historyDetailYellow)
        drawPath(star, d.historyDetailYellow, style = Stroke(size.minDimension * .09f, join = StrokeJoin.Round))
    }
}

@Composable
private fun HistoryExerciseRecord(
    exercise: WorkoutExercise, sets: List<WorkoutSet>, options: HistoryOptions, thumbnail: @Composable () -> Unit,
) {
    val top = sets.mapNotNull { it.weightMg }.maxOrNull()
    val estimated = sets.mapNotNull { estimatedWeight(it, options.brzycki) }.maxOrNull()
    Row(Modifier.fillMaxWidth().padding(horizontal = d.historyInset, vertical = d.historyDetailExerciseGap / 2),
        horizontalArrangement = Arrangement.spacedBy(d.historyLegendGap), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(d.historyDot)) {
            Text(exercise.displayName(), color = d.text, fontSize = d.historyRowTitle, fontWeight = FontWeight.Bold)
            if (!exercise.isTimedHold) Text(gymString(R.string.set_weight_summary,
                top?.let { "${compactWeight(it, options.unit)} ${options.unit}" } ?: "—",
                estimated?.let { "${compactWeight(it, options.unit)} ${options.unit}" } ?: "—"),
                color = d.muted, fontSize = d.historyRowMeta, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(d.historyDot)) {
                for (set in sets) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val weight = if (exercise.isTimedHold) set.holdMillis()?.let {
                            gymString(R.string.duration_seconds, (it / 1000).toString())
                        } ?: "—" else compactWeight(set.weightMg, options.unit)
                        Box(Modifier.size(d.historyDetailSet).background(d.accent, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(weight, color = Color.Black, maxLines = 1, fontWeight = FontWeight.Bold,
                                fontSize = if (weight.length > 4) d.historyDetailUnit else d.historyRowTitle)
                        }
                        if (!exercise.isTimedHold) Text(set.reps?.let { gymString(R.string.completed_rep_count, it) } ?: "—",
                            color = d.muted, fontSize = d.historyRowMeta, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        thumbnail()
    }
}

private fun compactWeight(value: Long?, unit: String): String {
    val weight = weightText(value, unit)
    return weight.toBigDecimalOrNull()?.setScale(2, java.math.RoundingMode.HALF_UP)?.stripTrailingZeros()?.toPlainString() ?: "—"
}

private fun estimatedWeight(set: WorkoutSet, brzycki: Boolean): Long? {
    val weight = set.weightMg?.takeIf { it > 0 } ?: return null
    val reps = set.reps?.takeIf { it > 0 } ?: return null
    return when {
        reps == 1 -> weight
        brzycki && reps >= 37 -> null
        brzycki -> (weight * (36.0 / (37 - reps))).toLong()
        else -> (weight * (1.0 + reps / 30.0)).toLong()
    }
}
