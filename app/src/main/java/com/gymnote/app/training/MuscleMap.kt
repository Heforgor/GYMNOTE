package com.gymnote.app.training

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gymnote.app.R
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.gymString

@Composable
fun MuscleMap(primary: Set<String>, secondary: Set<String>, modifier: Modifier = Modifier) {
    val labels = gymString(R.string.muscle_map_description, displayMuscles(primary.joinToString(", ")),
        displayMuscles(secondary.joinToString(", ")))
    val loads = remember(primary, secondary) {
        val primaryRegions = primary.flatMap(::workoutMuscleGroups).toSet()
        val secondaryRegions = secondary.flatMap(::workoutMuscleGroups).toSet() - primaryRegions
        primaryRegions.associateWith { MuscleLoad(primary = WorkoutDesign.mediumLoad) } +
            secondaryRegions.associateWith { MuscleLoad(secondary = WorkoutDesign.mediumLoad) }
    }
    WorkoutAnatomy(loads, modifier.semantics { contentDescription = labels },
        height = WorkoutDesign.compactBodyHeight, showNote = false)
}
