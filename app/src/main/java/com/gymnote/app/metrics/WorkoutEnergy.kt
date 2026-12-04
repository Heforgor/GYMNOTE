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

// 2024 Adult Compendium, code 02054. Standard MET, with 5 kcal per litre of oxygen.
private const val STRENGTH_MET = 3.5
private const val OXYGEN_PER_MET = 3.5
private const val KCAL_PER_LITRE = 5.0

internal class WorkoutEnergyEstimator(weights: List<BodyRecord>) {
    private val byDate = TreeMap(
        weights.asSequence()
            .filter { it.deletedAt == null && it.weightKg?.let { kg -> kg.isFinite() && kg > 0 } == true }
            .sortedWith(compareByDescending<BodyRecord> { it.createdAt }.thenBy { it.id })
            .mapNotNull { reading -> dateOrNull(reading.date)?.let { date -> date to requireNotNull(reading.weightKg) } }
            .distinctBy { it.first }
            .toMap()
    )

    fun estimate(workout: Workout): Double? {
        if (workout.status != "FINISHED" || workout.deletedAt != null || workout.elapsedMs <= 0) return null
        val date = dateOrNull(workout.date) ?: return null
        val kg = byDate.lowerEntry(date)?.value ?: return null
        val minutes = workout.elapsedMs / 60_000.0
        val kcal = STRENGTH_MET * OXYGEN_PER_MET * kg * minutes / 1000.0 * KCAL_PER_LITRE
        return kcal.takeIf { it.isFinite() }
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
