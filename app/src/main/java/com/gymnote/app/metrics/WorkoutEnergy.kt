package com.gymnote.app.metrics

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.ui.gymString
import java.util.TreeMap

internal const val SHOW_WORKOUT_ENERGY = "showWorkoutEnergy"

// 2024 Adult Compendium의 근력운동 02054와 표준 kcal 환산식.
private const val STRENGTH_MET = 3.5

internal fun workoutEnergyKcal(weightKg: Double?, activeMs: Long): Double? {
    val kg = weightKg?.takeIf { it.isFinite() && it > 0 } ?: return null
    if (activeMs <= 0) return null
    return (3.5 * STRENGTH_MET * kg / 200.0 * (activeMs / 60_000.0)).takeIf(Double::isFinite)
}

internal class WorkoutEnergyEstimator(weights: List<BodyRecord>) {
    private val byDate = TreeMap(
        weights.asSequence()
            .filter { it.deletedAt == null && it.weightKg?.let { kg -> kg.isFinite() && kg > 0 } == true }
            .sortedWith(compareByDescending<BodyRecord> { it.createdAt }.thenBy { it.id })
            .mapNotNull { reading -> dateOrNull(reading.date)?.let { date -> date to requireNotNull(reading.weightKg) } }
            .distinctBy { it.first }
            .toMap()
    )

    fun hasWeightOnOrBefore(date: String): Boolean = dateOrNull(date)?.let { byDate.floorEntry(it) != null } == true

    fun estimate(workout: Workout): Double? {
        if (workout.status != "FINISHED" || workout.deletedAt != null || workout.elapsedMs <= 0) return null
        workout.estimatedKcal?.takeIf { it.isFinite() && it > 0 }?.let { return it }
        val date = dateOrNull(workout.date) ?: return null
        return workoutEnergyKcal(byDate.floorEntry(date)?.value, workout.elapsedMs)
    }
}

@Composable
internal fun rememberWorkoutEnergyEstimator(db: GymDatabase): WorkoutEnergyEstimator {
    val weights by remember(db) { db.dao().weightHistory() }.collectAsStateWithLifecycle(emptyList())
    return remember(weights) { WorkoutEnergyEstimator(weights) }
}

@Composable
internal fun workoutEnergyLabel(kcal: Double?): String =
    kcal?.let { gymString(R.string.energy_kcal, it.fmt(0)) } ?: "—"

@Composable
internal fun WorkoutEnergyMethod() {
    var show by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { show = true }) { Text(gymString(R.string.energy_method)) }
    if (show) AlertDialog(
        onDismissRequest = { show = false },
        title = { Text(gymString(R.string.energy_method)) },
        text = { Text(gymString(R.string.energy_explanation)) },
        confirmButton = { TextButton(onClick = { show = false }) { Text(gymString(R.string.close)) } }
    )
}
