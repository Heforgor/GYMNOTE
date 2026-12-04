package com.gymnote.app.ui

import androidx.compose.runtime.Composable
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.WorkoutExercise

internal fun exerciseName(nameKo: String, nameEn: String, language: String?): String =
    if (language == "en") nameEn.ifBlank { nameKo } else nameKo.ifBlank { nameEn }

@Composable
internal fun Exercise.displayName(): String = exerciseName(nameKo, nameEn, LocalOptions.current["language"])

@Composable
internal fun WorkoutExercise.displayName(): String = exerciseName(nameKo, nameEn, LocalOptions.current["language"])

@Composable
internal fun displayMuscles(value: String): String {
    if (LocalOptions.current["language"] != "en") return value
    return value.split(',', '/', '·').map(String::trim).filter(String::isNotEmpty)
        .map { optionLabel(it) }.joinToString(", ")
}

@Composable
internal fun weightModeLabel(value: String): String = when (value) {
    "external" -> gymString(R.string.weight_mode_external)
    "assisted" -> gymString(R.string.weight_mode_assisted)
    "bodyweight" -> gymString(R.string.equipment_bodyweight)
    else -> value
}
