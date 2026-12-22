package com.gymnote.app.training

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.optionLabel

internal val setTypes = listOf("일반", "웜업", "컴파운드", "슈퍼", "트라이", "드랍", "암랩", "실패", "보조")
internal val gripTypes = listOf("노멀", "오버핸드", "언더핸드", "뉴트럴", "와이드", "클로즈", "얼터네이트")
internal fun displayedExertion(rpe: Double, rir: Boolean): Double = if (rir) 10 - rpe else rpe

internal val rpeValues = listOf(null, 10.0, 9.5, 9.0, 8.5, 8.0, 7.0, 6.0)
private val exertionDescriptions = mapOf(
    10.0 to R.string.exertion_no_reps,
    9.5 to R.string.exertion_unsure_one,
    9.0 to R.string.exertion_one,
    8.5 to R.string.exertion_one_or_two,
    8.0 to R.string.exertion_two,
    7.0 to R.string.exertion_three,
    6.0 to R.string.exertion_four,
)
internal val restAdjustmentChoices = listOf(1, 5, 10, 15, 30, 60)
internal fun restAdjustment(value: String?, default: Int): Int =
    value?.toIntOrNull()?.takeIf { it in restAdjustmentChoices } ?: default

@Composable
internal fun SetDetails(
    row: WorkoutSet, mode: String, rir: Boolean, effectiveRest: Int, close: () -> Unit, apply: ((WorkoutSet) -> WorkoutSet) -> Unit
) {
    when (mode) {
        "type", "grip" -> {
            val type = mode == "type"
            EntryOptionSheet(gymString(if (type) R.string.set_type_label else R.string.grip_type_label), close) {
                (if (type) setTypes else gripTypes).forEach { value ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable {
                        apply { if (type) it.copy(type = value) else it.copy(grip = value) }
                    }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = value == if (type) row.type else row.grip, onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = WorkoutEntryDesign.accent,
                                unselectedColor = WorkoutEntryDesign.muted))
                        Text(optionLabel(value), Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
        "rpe" -> {
            var level by remember(row.id) { mutableStateOf(row.rpe) }
            EntryOptionSheet(if (rir) "RIR" else "RPE", close) {
                rpeValues.forEach { value ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).clickable { level = value }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(level == value, onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = WorkoutEntryDesign.accent,
                                unselectedColor = WorkoutEntryDesign.muted))
                        Text(value?.let { displayedExertion(it, rir).toBigDecimal().stripTrailingZeros().toPlainString() }
                            ?: gymString(R.string.rating_unset),
                            Modifier.padding(start = 10.dp).widthIn(min = 28.dp))
                        exertionDescriptions[value]?.let { description ->
                            Text(gymString(description), Modifier.padding(start = 8.dp),
                                color = WorkoutEntryDesign.muted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = close) { Text(gymString(R.string.cancel)) }
                    TextButton(onClick = { apply { it.copy(rpe = level) } }) { Text(gymString(R.string.confirm)) }
                }
            }
        }
        "rest" -> SetRestWheel(row.restSeconds, effectiveRest, close) { seconds ->
            apply { it.copy(restSeconds = seconds) }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SetRestWheel(initial: Int?, effectiveRest: Int, close: () -> Unit, save: (Int?) -> Unit) {
    val d = WorkoutEntryDesign
    val start = (initial ?: effectiveRest).coerceIn(0, 600)
    val seconds = remember(start) { ((0..600 step d.restWheelStep).toList() + start).distinct().sorted() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = seconds.indexOf(start))
    val fling = rememberSnapFlingBehavior(state)
    val scope = rememberCoroutineScope()
    val selected by remember(state, start) {
        derivedStateOf {
            val info = state.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.offset + it.size / 2 - center) }
                ?.index?.let(seconds::get) ?: start
        }
    }
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(WorkoutDesign.stopDialogCorner), color = WorkoutDesign.stopDialogBackground) {
            Column(Modifier.fillMaxWidth().padding(d.restWheelPadding), horizontalAlignment = Alignment.CenterHorizontally) {
                EntryMark("timer", d.yellow, Modifier.size(d.restWheelIcon))
                Text(gymString(R.string.set_rest_wheel_title), Modifier.padding(top = d.headingGap),
                    color = d.text, fontSize = d.restWheelTitle, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                LazyColumn(Modifier.fillMaxWidth().height(d.restWheelRow * 3),
                    state = state, flingBehavior = fling, contentPadding = PaddingValues(vertical = d.restWheelRow)) {
                    itemsIndexed(seconds, key = { _, value -> value }) { index, value ->
                        Box(Modifier.fillMaxWidth().height(d.restWheelRow).clickable {
                            scope.launch { state.animateScrollToItem(index) }
                        }, contentAlignment = Alignment.Center) {
                            Text("$value ${gymString(R.string.seconds)}", color = if (value == selected) d.yellow else d.text,
                                fontSize = if (value == selected) d.restWheelActiveText else d.restWheelText,
                                fontWeight = if (value == selected) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (initial != null) TextButton(onClick = { save(null) }, modifier = Modifier.weight(1f)) {
                        Text(gymString(R.string.use_default_rest), color = d.muted, textAlign = TextAlign.Center)
                    }
                    TextButton(onClick = close) { Text(gymString(R.string.cancel), color = d.accent) }
                    TextButton(onClick = { save(selected) }, enabled = !state.isScrollInProgress) {
                        Text(gymString(R.string.confirm), color = if (state.isScrollInProgress) d.muted else d.accent)
                    }
                }
            }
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
    EntryOptionSheet(title, close) {
        val d = WorkoutEntryDesign
        val shape = RoundedCornerShape(d.cellCorner)
        Row(Modifier.fillMaxWidth().padding(horizontal = d.inset), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(d.cellGap)) {
            @Composable fun Step(label: String, delta: Int) {
                Surface(onClick = { raw = ((count ?: defaults) + delta).coerceIn(0, 600).toString() },
                    shape = shape, color = d.cell, contentColor = d.accent, modifier = Modifier.size(58.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(label, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                }
            }
            Step("−$interval", -interval)
            OutlinedTextField(raw, { if (it.length <= 3 && it.all(Char::isDigit)) raw = it },
                Modifier.weight(1f), shape = shape,
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    color = d.text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                suffix = { Text(gymString(R.string.seconds), style = MaterialTheme.typography.labelSmall) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = d.cell, unfocusedContainerColor = d.cell,
                    focusedBorderColor = d.accent, unfocusedBorderColor = d.muted),
                singleLine = true, isError = count == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Step("+$interval", interval)
        }
        Text(gymString(R.string.rest_by_exercise), Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
            color = d.muted, style = MaterialTheme.typography.labelMedium)
        EntryOptionRow("timer", gymString(R.string.use_default_rest)) { save(null) }
        Row(Modifier.fillMaxWidth().padding(end = d.inset), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = close) { Text(gymString(R.string.cancel), color = d.muted) }
            TextButton(onClick = { save(count) }, enabled = count != null) {
                Text(gymString(R.string.confirm), color = if (count != null) d.accent else d.muted)
            }
        }
    }
}
