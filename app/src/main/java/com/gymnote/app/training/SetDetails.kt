package com.gymnote.app.training

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.optionLabel

internal val setTypes = listOf("일반", "웜업", "컴파운드", "슈퍼", "트라이", "드랍", "암랩", "실패", "보조")
internal val gripTypes = listOf("노멀", "오버핸드", "언더핸드", "뉴트럴", "와이드", "클로즈", "얼터네이트")
internal val rpeValues = listOf(null, 10.0, 9.5, 9.0, 8.5, 8.0, 7.0, 6.0)
internal val restAdjustmentChoices = listOf(1, 5, 10, 15, 30, 60)
internal fun restAdjustment(value: String?, default: Int): Int =
    value?.toIntOrNull()?.takeIf { it in restAdjustmentChoices } ?: default

@Composable
internal fun SetDetails(row: WorkoutSet, mode: String, rir: Boolean, close: () -> Unit, apply: ((WorkoutSet) -> WorkoutSet) -> Unit) {
    when (mode) {
        "type", "grip" -> {
            val type = mode == "type"
            Options(gymString(if (type) R.string.set_type_label else R.string.grip_type_label), close) {
                (if (type) setTypes else gripTypes).forEach { value ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable {
                        apply { if (type) it.copy(type = value) else it.copy(grip = value) }
                    }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = value == if (type) row.type else row.grip, onClick = null)
                        Text(optionLabel(value), Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
        "rpe" -> {
            var level by remember(row.id) { mutableStateOf(row.rpe) }
            Options(if (rir) "RIR" else "RPE", close) {
                rpeValues.forEach { value ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).clickable { level = value }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(level == value, onClick = null)
                        Text(value?.let { (if (rir) 10 - it else it).toBigDecimal().stripTrailingZeros().toPlainString() }
                            ?: gymString(R.string.rating_unset),
                            Modifier.padding(start = 10.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = close) { Text(gymString(R.string.cancel)) }
                    TextButton(onClick = { apply { it.copy(rpe = level) } }) { Text(gymString(R.string.confirm)) }
                }
            }
        }
        "rest" -> RestSetting(gymString(R.string.set_rest_setting), row.restSeconds, close) { seconds ->
            apply { it.copy(restSeconds = seconds) }
        }
    }
}

@Composable
internal fun RestSetting(title: String, initial: Int?, close: () -> Unit, save: (Int?) -> Unit) {
    val options = LocalOptions.current
    val defaults = options["restSeconds"]?.toIntOrNull()?.coerceIn(0, 600) ?: 60
    val interval = restAdjustment(options["restSettingStep"], 10)
    var raw by rememberSaveable { mutableStateOf((initial ?: defaults).toString()) }
    val count = raw.toIntOrNull()?.takeIf { it in 0..600 }
    AlertDialog(
        onDismissRequest = close, title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                TextButton(onClick = { raw = ((count ?: defaults) + interval).coerceAtMost(600).toString() }) {
                    Text("+ ${gymString(R.string.duration_seconds, interval.toString())}")
                }
                OutlinedTextField(raw, { if (it.length <= 3 && it.all(Char::isDigit)) raw = it },
                    Modifier.width(110.dp), suffix = { Text(gymString(R.string.seconds)) }, singleLine = true,
                    isError = count == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                TextButton(onClick = { raw = ((count ?: defaults) - interval).coerceAtLeast(0).toString() }) {
                    Text("− ${gymString(R.string.duration_seconds, interval.toString())}")
                }
                TextButton(onClick = { save(null) }) { Text(gymString(R.string.use_default_rest)) }
            }
        },
        confirmButton = { TextButton(onClick = { save(count) }, enabled = count != null) { Text(gymString(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } }
    )
}
