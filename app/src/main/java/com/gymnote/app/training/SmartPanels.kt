package com.gymnote.app.training

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.R
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.fmt
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.popupBackground

@Composable
internal fun TrainingTarget(
    plan: ProgressionPlan, row: WorkoutSet?, unit: String, routine: Boolean, close: () -> Unit,
    save: (ProgressionPlan, asDefault: Boolean) -> Unit,
) {
    val setTarget = row?.let { plan.overrides[it.id] }
    val range = if (row == null) plan.reps else setTarget?.reps
    var lower by rememberSaveable { mutableStateOf(range?.first?.toString().orEmpty()) }
    var upper by rememberSaveable { mutableStateOf(range?.last?.toString().orEmpty()) }
    var step by rememberSaveable { mutableStateOf(displayWeight(plan.stepMg, "kg")) }
    var weight by rememberSaveable { mutableStateOf(displayWeight(setTarget?.weightMg, unit)) }
    var count by rememberSaveable { mutableStateOf(plan.count?.toString().orEmpty()) }
    var enabled by rememberSaveable { mutableStateOf(plan.enabled) }
    var asDefault by rememberSaveable { mutableStateOf(!routine && row == null) }
    val lowerValue = lower.toIntOrNull()
    val upperValue = upper.toIntOrNull()
    val reps = if (lowerValue != null && upperValue != null && lowerValue in 1..upperValue) lowerValue..upperValue else null
    val increment = weightMg(step, "kg")?.takeIf { it > 0 }
    val weightTarget = weightMg(weight, unit)?.takeIf { it > 0 }
    val countTarget = count.toIntOrNull()?.takeIf { it > 0 }
    val valid = (reps != null || lower.isBlank() && upper.isBlank()) &&
        if (row == null) (increment != null || step.isBlank()) && (countTarget != null || count.isBlank())
        else weightTarget != null || weight.isBlank()
    AlertDialog(onDismissRequest = close,
        containerColor = popupBackground(MaterialTheme.colorScheme.surfaceContainerHigh),
        title = { Text(gymString(if (row == null) R.string.rep_and_weight_targets else R.string.progression_set_target)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (row == null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(gymString(R.string.overload_suggestions), Modifier.weight(1f))
                        Switch(enabled, { enabled = it })
                    }
                    ProgressionField(count, { count = it }, gymString(R.string.progression_set_count))
                    Text(gymString(R.string.progression_count_help), style = MaterialTheme.typography.bodySmall)
                }
                ProgressionField(lower, { lower = it }, gymString(R.string.min_reps))
                ProgressionField(upper, { upper = it }, gymString(R.string.max_reps))
                if (row == null) {
                    ProgressionField(step, { step = it }, gymString(R.string.weight_step_kg), decimal = true)
                    if (!routine) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(asDefault, { asDefault = it })
                            Text(gymString(R.string.progression_save_default))
                        }
                    }
                    Text(gymString(R.string.progression_priority), style = MaterialTheme.typography.bodySmall)
                } else {
                    ProgressionField(weight, { weight = it }, gymString(R.string.progression_target_weight, unit), decimal = true)
                    Text(gymString(R.string.progression_inherit), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                if (row == null) save(plan.copy(enabled = enabled, reps = reps, stepMg = increment, count = countTarget), asDefault)
                else {
                    val overrides = if (reps == null && weightTarget == null) plan.overrides - row.id
                    else plan.overrides + (row.id to SetProgressionTarget(reps, weightTarget))
                    save(plan.copy(overrides = overrides), false)
                }
            }) { Text(gymString(R.string.save)) }
        })
}

@Composable
private fun ProgressionField(value: String, change: (String) -> Unit, label: String, decimal: Boolean = false) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number))
}

@Composable
internal fun ProgressionPanel(
    suggestion: ProgressionSuggestion, unit: String, rir: Boolean, canApply: Boolean, apply: () -> Unit,
) {
    val d = WorkoutEntryDesign
    var expanded by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    val label = gymString(when (suggestion.kind) {
        ProgressionKind.AddWeight -> R.string.progression_increase_weight
        ProgressionKind.LargeStep -> R.string.progression_increase_earned
        ProgressionKind.AddRep -> R.string.progression_increase_reps
        ProgressionKind.ReviewReduction -> R.string.progression_reduce
        ProgressionKind.Changed -> R.string.progression_defer
        else -> R.string.progression_maintain
    })
    val weight = suggestion.weightMg
    val reps = suggestion.reps
    Column(Modifier.fillMaxWidth()) {
        WorkoutStatsRow(gymString(R.string.progression_title), d.text, onClick = { expanded = !expanded }) {
            val rotation by animateFloatAsState(if (expanded) 90f else 0f, tween(160), label = "progressionArrow")
            Box(Modifier.weight(1.2f), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (weight != null && reps != null) {
                        ProgressionValue(displayWeight(weight, unit), unit, reps, Modifier.weight(1f, fill = false))
                    } else Text(label, Modifier.weight(1f, fill = false), color = d.accent,
                        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    MenuIcon("next", d.muted, Modifier.size(17.dp).rotate(rotation))
                }
            }
        }
        if (expanded) Column(Modifier.padding(start = d.cellGap + d.icon + d.cellGap, end = d.cellGap,
            bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(gymString(R.string.progression_set_result, suggestion.position + 1, label), color = d.text)
            if (suggestion.kind == ProgressionKind.LargeStep) {
                val warning = Color(0xFFEACB43)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EntryMark("warning", warning, Modifier.size(18.dp))
                    Text(gymString(R.string.progression_warning_large, suggestion.stepPercent?.fmt(1).orEmpty()),
                        Modifier.weight(1f), color = warning, style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp)
                }
            }
            val reason = when (suggestion.kind) {
                ProgressionKind.AddWeight -> gymString(R.string.progression_reason_increase, suggestion.stepPercent?.fmt(1).orEmpty())
                ProgressionKind.AddRep -> gymString(R.string.progression_reason_reps)
                ProgressionKind.Confirm -> gymString(R.string.progression_reason_confirm)
                ProgressionKind.ReviewReduction -> gymString(R.string.progression_reason_reduce)
                ProgressionKind.LargeStep -> gymString(R.string.progression_reason_large)
                ProgressionKind.UnavailableWeight -> gymString(R.string.progression_reason_plates)
                ProgressionKind.Incomplete -> gymString(R.string.progression_reason_incomplete)
                ProgressionKind.Changed -> gymString(R.string.progression_reason_changed)
                ProgressionKind.Maintain -> gymString(R.string.progression_reason_maintain)
            }
            Text(reason, color = d.muted, style = MaterialTheme.typography.bodyMedium, lineHeight = 21.sp)
            if (suggestion.kind != ProgressionKind.Changed) {
                Text(gymString(R.string.progression_achieved, suggestion.achieved, suggestion.completed, suggestion.expected),
                    color = d.muted, style = MaterialTheme.typography.bodySmall)
            }
            suggestion.volumeChange?.let { delta ->
                Text(gymString(R.string.progression_volume, suggestion.previousSetCount ?: 0, suggestion.completed, delta.fmt(1)),
                    color = d.muted, style = MaterialTheme.typography.bodySmall)
            }
            suggestion.exertion?.let {
                Text("${if (rir) "RIR" else "RPE"} ${displayedExertion(it, rir).fmt(1)}",
                    color = d.muted, style = MaterialTheme.typography.bodySmall)
            }
            Row {
                if (canApply && weight != null && reps != null) TextButton(onClick = apply) {
                    Text(gymString(R.string.apply_suggestion))
                }
                TextButton(onClick = { help = true }) { Text(gymString(R.string.progression_help)) }
            }
        }
    }
    if (help) AlertDialog(onDismissRequest = { help = false },
        containerColor = popupBackground(MaterialTheme.colorScheme.surfaceContainerHigh),
        title = { Text(gymString(R.string.progression_help)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(gymString(R.string.progression_help_research))
                Text(gymString(R.string.progression_help_rules))
                Text(gymString(R.string.progression_help_sources), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { help = false }) { Text(gymString(R.string.close)) } })
}

@Composable
private fun ProgressionValue(weight: String, unit: String, reps: Int, modifier: Modifier) {
    val style = MaterialTheme.typography.labelMedium
    val measure = rememberTextMeasurer()
    val formatted = gymString(R.string.progression_value, weight, unit, reps)
    val numberColor = LocalContentColor.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
        val width = with(LocalDensity.current) { maxWidth.roundToPx() }
        val line = remember(formatted, width, style, measure, numberColor) {
            fun value(scale: Float) = buildAnnotatedString {
                formatted.forEach { character ->
                    val numeric = character.isDigit() || character == '.' || character == ','
                    withStyle(SpanStyle(fontSize = style.fontSize * scale * if (numeric) 1.35f else 1f,
                        color = if (numeric) numberColor else Color.Unspecified)) {
                        append(character)
                    }
                }
            }
            val preferred = value(1f)
            val desiredWidth = measure.measure(preferred, style, softWrap = false).size.width
            if (desiredWidth > width) value(width.toFloat() / desiredWidth) else preferred
        }
        Text(line, color = WorkoutEntryDesign.accent, style = style, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun WorkoutStatsRow(
    title: String, color: Color, onClick: () -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val d = WorkoutEntryDesign
    Row(Modifier.fillMaxWidth().heightIn(min = d.touch).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = d.cellGap), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(d.cellGap)) {
        MenuIcon("chart", d.accent, Modifier.size(d.icon))
        Text(title, Modifier.weight(1f), color = color, fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelLarge)
        trailing()
    }
}


