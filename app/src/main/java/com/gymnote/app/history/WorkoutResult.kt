package com.gymnote.app.history

import com.gymnote.app.ui.displayName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.WorkoutEnergyMethod
import com.gymnote.app.metrics.rememberWorkoutEnergyEstimator
import com.gymnote.app.metrics.workoutEnergyLabel
import com.gymnote.app.training.EditText
import com.gymnote.app.training.MuscleMap
import com.gymnote.app.training.ExerciseThumbnail
import com.gymnote.app.training.ExerciseVisualCredit
import com.gymnote.app.training.ExerciseVisualPreview
import com.gymnote.app.training.Options
import com.gymnote.app.training.rememberExerciseVisuals
import com.gymnote.app.training.Solid
import com.gymnote.app.training.elapsed
import com.gymnote.app.training.muscles
import com.gymnote.app.training.rememberWrite

@Composable
internal fun RatingRow(rating: Int?, enabled: Boolean = true, choose: (Int?) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        for (value in 1..5) {
            TextButton(onClick = { choose(value.takeUnless { it == rating }) }, enabled = enabled,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "평가 ${value}점" },
                contentPadding = PaddingValues(0.dp)) {
                Text(if (value <= (rating ?: 0)) "★" else "☆", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

@Composable
fun WorkoutResultScreen(db: GymDatabase, workoutId: String, onHome: () -> Unit) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val settings by remember(db) { dao.settings() }.collectAsStateWithLifecycle(emptyList())
    val opts = settings.historyOptions()
    val row = workouts.find { it.id == workoutId && it.status == "FINISHED" && it.deletedAt == null }
    var detail by rememberSaveable { mutableStateOf(false) }
    var editTitle by rememberSaveable { mutableStateOf(false) }
    var editMemo by rememberSaveable { mutableStateOf(false) }
    val write = rememberWrite()
    fun update(transform: (Workout) -> Workout) = write {
        db.withTransaction {
            val latest = requireNotNull(dao.workout(workoutId)?.takeIf { it.status == "FINISHED" && it.deletedAt == null })
            dao.save(transform(latest).copy(updatedAt = System.currentTimeMillis()))
        }
    }
    BackHandler { if (detail) detail = false else onHome() }
    if (detail) {
        HistoryDetail(db, workoutId, opts, { detail = false })
    } else if (row != null) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(gymString(R.string.workout_complete), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { editTitle = true }) { Text("${row.title}  ✎", style = MaterialTheme.typography.titleLarge) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(row.date, style = MaterialTheme.typography.bodySmall)
                            Text(clockLabel(row, opts), style = MaterialTheme.typography.bodySmall)
                            Text(elapsed(row.elapsedMs), style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        RatingRow(row.rating) { rating -> update { it.copy(rating = rating) } }
                    }
                    TextButton(onClick = { editMemo = true }) { Text(if (row.memo.isBlank()) "메모 쓰기" else "메모 편집") }
                    if (row.memo.isNotBlank()) Text(row.memo, Modifier.padding(horizontal = 8.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Solid(gymString(R.string.details), { detail = true }, Modifier.weight(1f))
                OutlinedButton(onClick = onHome, modifier = Modifier.weight(1f), shape = RoundedCornerShape(7.dp)) {
                    Text(gymString(R.string.back_home))
                }
            }
        }
    }
    if (row != null && editTitle) EditText(gymString(R.string.workout_name), row.title, { editTitle = false }) { title ->
        update { it.copy(title = title) }
        editTitle = false
    }
    if (row != null && editMemo) EditText(gymString(R.string.workout_note), row.memo, { editMemo = false }, allowBlank = true) { memo ->
        update { it.copy(memo = memo) }
        editMemo = false
    }
}

@Composable
internal fun HistoryDetail(
    db: GymDatabase, workoutId: String, options: HistoryOptions, onBack: () -> Unit, onMore: (() -> Unit)? = null
) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val row = workouts.find { it.id == workoutId && it.status == "FINISHED" && it.deletedAt == null }
    val items = exercises.filter { it.workoutId == workoutId }
    val ids = items.map { it.id }.toSet()
    val completed = sets.filter { it.instanceId in ids && options.includes(it) }
    val totalVolumeMg = completed.sumOf { setVolume(it) }
    val visuals = rememberExerciseVisuals()
    var preview by remember(workoutId) { mutableStateOf<WorkoutExercise?>(null) }
    Column(Modifier.fillMaxSize()) {
        HistoryHeader(row?.title ?: gymString(R.string.workout_details), onBack) {
            if (onMore != null) HistoryAction(gymString(R.string.more), onMore)
        }
        if (row != null) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("${row.date} · ${clockLabel(row, options)}", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
                val included = completed.map { it.instanceId }.toSet()
                val used = items.filter { it.id in included }
                MuscleMap(used.flatMap { muscles(it.primaryMuscle) }.toSet(), used.flatMap { muscles(it.secondaryMuscle) }.toSet())
                val energy = if (options.showWorkoutEnergy) {
                    val estimate = rememberWorkoutEnergyEstimator(db).estimate(row)
                    listOf(gymString(R.string.estimated_energy_short) to workoutEnergyLabel(estimate))
                } else emptyList()
                listOf(
                    listOf(gymString(R.string.exercise) to gymString(R.string.session_count, 1),
                        gymString(R.string.rating) to (row.rating?.let { gymString(R.string.rating_points, it) } ?: "—"),
                        gymString(R.string.workout_duration) to elapsed(row.elapsedMs),
                        gymString(R.string.training_volume) to "${weightText(totalVolumeMg, options.unit)} ${options.unit}"),
                    listOf(gymString(R.string.movement) to "${items.size}", gymString(R.string.completed_sets) to "${completed.size}",
                        gymString(R.string.repetition_count) to completed.sumOf { (it.reps ?: 0).toLong() }.toString()) + energy
                ).forEach { stats ->
                    Row(Modifier.fillMaxWidth()) {
                        stats.forEach { (label, detail) ->
                            Column(Modifier.weight(1f).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(detail, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                                Text(label, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                if (options.showWorkoutEnergy) WorkoutEnergyMethod()
                if (row.memo.isNotBlank()) Text(row.memo, Modifier.padding(vertical = 6.dp))
                HorizontalDivider()
            }
            items(items, key = { it.id }) { exercise ->
                val itemSets = completed.filter { it.instanceId == exercise.id }
                val top = itemSets.mapNotNull { it.weightMg }.maxOrNull()
                val estimated = itemSets.mapNotNull { estimatedWeight(it, options.brzycki) }.maxOrNull()
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = gymString(R.string.exercise_visual))
                    { preview = exercise }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExerciseThumbnail(visuals[exercise.exerciseId], 38.dp)
                    Column {
                        Text(exercise.displayName(), style = MaterialTheme.typography.titleMedium)
                        ExerciseVisualCredit(visuals[exercise.exerciseId])
                    }
                }
                Text(
                    gymString(R.string.set_weight_summary, weightText(top, options.unit).ifEmpty { "—" },
                        weightText(estimated, options.unit).ifEmpty { "—" }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemSets.forEach { set ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(weightText(set.weightMg, options.unit).ifBlank { "—" },
                                    color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1)
                            }
                            Text(gymString(R.string.completed_rep_count, set.reps ?: 0), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
    preview?.let { exercise ->
        Options(exercise.displayName(), { preview = null }) {
            ExerciseVisualPreview(visuals[exercise.exerciseId], exercise.exerciseId, exercise.displayName())
        }
    }
}

private fun setVolume(set: WorkoutSet) = ((set.weightMg ?: 0) * (set.reps ?: 0).toDouble()).toLong()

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
