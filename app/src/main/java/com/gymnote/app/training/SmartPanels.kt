package com.gymnote.app.training

import com.gymnote.app.metrics.fmt

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.*

@Composable
internal fun TrainingTarget(
    options: Map<String, String>, itemId: String, close: () -> Unit,
    save: (min: Int, max: Int, stepMg: Long) -> Unit
) {
    var lower by rememberSaveable { mutableStateOf(options["overloadMin:$itemId"].orEmpty()) }
    var upper by rememberSaveable { mutableStateOf(options["overloadMax:$itemId"].orEmpty()) }
    var step by rememberSaveable { mutableStateOf(displayWeight(options["stepMg:$itemId"]?.toLongOrNull(), "kg")) }
    val lowerValue = lower.toIntOrNull()
    val upperValue = upper.toIntOrNull()
    val change = weightMg(step, "kg")
    AlertDialog(onDismissRequest = close, title = { Text(gymString(R.string.rep_and_weight_targets)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(lower, { lower = it }, label = { Text(gymString(R.string.min_reps)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(upper, { upper = it }, label = { Text(gymString(R.string.max_reps)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            OutlinedTextField(step, { step = it }, label = { Text(gymString(R.string.weight_step_kg)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
        }
    }, dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } },
        confirmButton = { TextButton(
            enabled = lowerValue != null && upperValue != null && lowerValue in 1..upperValue && change != null && change > 0,
            onClick = { save(requireNotNull(lowerValue), requireNotNull(upperValue), requireNotNull(change)) }
        ) { Text(gymString(R.string.save)) } })
}

@Composable
internal fun PriorPanel(
    previous: PriorExercise?, gymName: String?, sameGym: Boolean, unit: String, comparison: List<WorkoutSet>,
    proposed: Overload?, chooseOther: () -> Unit, apply: () -> Unit, applyOverload: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        if (previous == null) Text(gymString(R.string.no_prior_match), style = MaterialTheme.typography.bodySmall)
        else {
            Text("${previous.workout.date} · ${gymName ?: "장소 미지정"}", style = MaterialTheme.typography.titleSmall)
            previous.sets.forEach { row ->
                val rating = row.rpe?.let { " · RPE $it" }.orEmpty()
                Text("${row.position + 1}세트 · ${displayWeight(row.weightMg, unit).ifBlank { "—" }} $unit × ${row.reps ?: 0}회 · ${row.grip}$rating",
                    style = MaterialTheme.typography.bodySmall)
            }
            val before = previous.sets.sumOf { (it.weightMg ?: 0) * (it.reps ?: 0).toDouble() }
            val current = comparison.sumOf { (it.weightMg ?: 0) * (it.reps ?: 0).toDouble() }
            if (before > 0 && comparison.isNotEmpty()) {
                Text("이전 대비 완료 볼륨 ${((current / before - 1) * 100).fmt()}%",
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = apply) { Text(gymString(R.string.use_previous)) }
            if (proposed != null && sameGym) {
                Text("${proposed.kind} 제안 · ${displayWeight(proposed.weight, unit)} $unit", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = applyOverload) { Text(gymString(R.string.apply_suggestion)) }
            }
        }
        TextButton(onClick = chooseOther) { Text(if (sameGym) "다른 장소 기록 보기" else "같은 장소 기록 보기") }
    }
}
