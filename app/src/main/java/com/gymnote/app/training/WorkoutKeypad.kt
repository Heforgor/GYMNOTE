package com.gymnote.app.training

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal data class KeyAmounts(val small: Double, val large: Double)

internal fun keyAmounts(settings: Map<String, String>, weight: Boolean, exerciseStep: Double? = null): KeyAmounts {
    val kind = if (weight) "Weight" else "Reps"
    fun step(label: String, fallback: Double): Double =
        (settings["key$label$kind"] ?: settings["key$label"])?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in 0.000001..1000.0 && (weight || it % 1 == 0.0) } ?: fallback
    return KeyAmounts(exerciseStep?.takeIf { weight && it.isFinite() && it > 0 } ?: step("Small", 1.0), step("Large", 5.0))
}

internal fun validSetNumber(value: String, weight: Boolean, final: Boolean = false) =
    if (weight) value.matches(Regex("[0-9]{0,8}([.][0-9]{0,6})?")) && (!final || value != ".")
    else value.matches(Regex("[0-9]{0,6}"))

private data class Key(
    val label: String,
    val description: String = label,
    val span: Float = 1f,
    val repeat: Boolean = false,
    val confirm: Boolean = false,
    val action: (() -> Unit)?,
)

@Composable
internal fun WorkoutKeypad(
    weight: Boolean,
    options: Map<String, String>,
    amounts: KeyAmounts = keyAmounts(options, weight),
    digit: ((String) -> Unit)? = null,
    erase: (() -> Unit)? = null,
    increment: ((Double) -> Unit)? = null,
    move: ((Int) -> Unit)? = null,
    confirm: (() -> Unit)? = null,
) {
    val height = (options["keyHeight"]?.toIntOrNull() ?: 48).coerceIn(44, 64).dp
    val haptics = LocalHapticFeedback.current
    fun number(s: String) = Key(s, action = digit?.let { a -> { a(s) } })
    fun adjust(value: Double, large: Boolean): Key {
        val absolute = kotlin.math.abs(value)
        val sign = if (value < 0) "−" else "+"
        val label = sign + if (large || absolute != 1.0) labelAmount(absolute) else ""
        val description = if (value < 0) "${labelAmount(absolute)} 줄이기" else "${labelAmount(absolute)} 늘리기"
        return Key(label, description, repeat = true, action = increment?.let { a -> { a(value) } })
    }
    val rows = listOf(
        listOf(number("1"), number("2"), number("3"),
            Key("‹", "이전 입력 칸", action = move?.let { a -> { a(-1) } }),
            Key("›", "다음 입력 칸", action = move?.let { a -> { a(1) } })),
        listOf(number("4"), number("5"), number("6"), adjust(-amounts.small, false), adjust(amounts.small, false)),
        listOf(number("7"), number("8"), number("9"), adjust(-amounts.large, true), adjust(amounts.large, true)),
        listOf(Key(if (weight) "." else "", "소수점", action = if (weight) digit?.let { a -> { a(".") } } else null),
            number("0"), Key("⌫", "지우기", action = erase), Key("✓", "확인", span = 2f, confirm = true, action = confirm))
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            rows.forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    line.forEach { key ->
                        val modifier = Modifier.weight(key.span).height(height)
                        val background = if (key.confirm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                        val ink = if (key.confirm) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        val action = key.action?.let { click ->
                            {
                                if (options["haptics"] != "false") haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                click()
                            }
                        }
                        when {
                            action == null -> Box(modifier.background(background, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                                Text(key.label, color = ink)
                            }
                            key.repeat -> RepeatKey(key.label, key.description, action, modifier)
                            else -> TextButton(onClick = action, modifier = modifier.semantics { contentDescription = key.description },
                                contentPadding = PaddingValues(1.dp),
                                colors = ButtonDefaults.textButtonColors(containerColor = background, contentColor = ink),
                                shape = RoundedCornerShape(4.dp)) { Text(key.label) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepeatKey(label: String, description: String, action: () -> Unit, modifier: Modifier) {
    val latestAction by rememberUpdatedState(action)
    val holdDelay = LocalViewConfiguration.current.longPressTimeoutMillis
    var pressed by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme
    Box(
        modifier.background(if (pressed) surface.secondaryContainer else surface.surfaceVariant, RoundedCornerShape(4.dp))
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick { latestAction(); true }
            }.pointerInput(holdDelay) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    pressed = true
                    try {
                        val tap = withTimeoutOrNull(holdDelay) { waitForUpOrCancellation() != null }
                        if (tap == true) latestAction()
                        if (tap == null) {
                            do {
                                latestAction()
                            } while (withTimeoutOrNull(110L) { waitForUpOrCancellation(); true } == null)
                        }
                    } finally {
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = surface.onSurfaceVariant)
    }
}

internal fun labelAmount(n: Double): String = n.toBigDecimal().stripTrailingZeros().toPlainString()
