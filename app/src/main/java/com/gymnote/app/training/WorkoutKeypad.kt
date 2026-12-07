package com.gymnote.app.training

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyListState
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.ui.currentGymResources

internal data class KeypadField(val setId: String, val weight: Boolean)

internal data class KeypadVerticalBounds(val top: Float, val bottom: Float)

internal fun keypadRevealDistance(field: KeypadVerticalBounds, viewport: KeypadVerticalBounds): Float = when {
    field.top >= viewport.top && field.bottom <= viewport.bottom -> 0f
    field.bottom > viewport.bottom -> field.bottom - viewport.bottom
    else -> field.top - viewport.top
}

private fun LayoutCoordinates.verticalBounds(): KeypadVerticalBounds {
    val top = positionInRoot().y
    return KeypadVerticalBounds(top, top + size.height)
}

internal class KeypadViewport {
    val visibility = MutableTransitionState(false)
    var dragOffset by mutableFloatStateOf(0f)
    var dragging by mutableStateOf(false)
    var bounds by mutableStateOf<KeypadVerticalBounds?>(null)
        private set
    private var activeField: KeypadField? = null
    private var measuredField by mutableStateOf<KeypadVerticalBounds?>(null)

    fun select(field: KeypadField?) {
        if (activeField != field) {
            activeField = field
            measuredField = null
        }
        visibility.targetState = field != null
    }

    fun measure() = Modifier.onGloballyPositioned { bounds = it.verticalBounds() }

    fun measureField(field: KeypadField) = Modifier.onGloballyPositioned {
        if (activeField == field) measuredField = it.verticalBounds()
    }

    fun boundsOf(field: KeypadField) = measuredField?.takeIf { activeField == field }
}

@Composable
internal fun rememberKeypadViewport(list: LazyListState, field: KeypadField?, itemIndex: Int): KeypadViewport {
    val viewport = remember(list) { KeypadViewport() }
    SideEffect { viewport.select(field) }
    LaunchedEffect(list, field, itemIndex) {
        if (field == null || itemIndex < 0) return@LaunchedEffect
        snapshotFlow { viewport.visibility.currentState && viewport.visibility.targetState && viewport.visibility.isIdle }
            .first { it }
        // Measure the final list viewport, which excludes the keypad and any fixed controls.
        withFrameNanos { }
        val layout = list.layoutInfo
        val visible = layout.visibleItemsInfo
        if (visible.none { it.index == itemIndex }) {
            // A lazy item outside the viewport has no coordinates. Bring only its leading edge into view.
            val bottomOffset = if (itemIndex > (visible.lastOrNull()?.index ?: -1))
                (layout.viewportEndOffset - layout.afterContentPadding - 1).coerceAtLeast(0) else 0
            list.scrollToItem(itemIndex, -bottomOffset)
            withFrameNanos { }
        }
        val distance = snapshotFlow {
            val fieldBounds = viewport.boundsOf(field)
            val viewportBounds = viewport.bounds
            if (fieldBounds != null && viewportBounds != null) keypadRevealDistance(fieldBounds, viewportBounds) else null
        }.filterNotNull().first()
        if (distance != 0f) list.scrollBy(distance)
    }
    return viewport
}

@Composable
internal fun AnimatedWorkoutKeypad(viewport: KeypadViewport, content: @Composable () -> Unit) {
    val closing = !viewport.visibility.targetState
    val offset by animateFloatAsState(viewport.dragOffset,
        if (viewport.dragging || closing) snap() else tween(GymMotion.keypad), label = "Keypad drag")
    LaunchedEffect(viewport) {
        snapshotFlow { !viewport.visibility.currentState && !viewport.visibility.targetState && viewport.visibility.isIdle }
            .collect { hidden -> if (hidden) viewport.dragOffset = 0f }
    }
    AnimatedVisibility(visibleState = viewport.visibility,
        enter = slideInVertically(tween(GymMotion.keypad)) { it } +
            expandVertically(tween(GymMotion.keypad), expandFrom = Alignment.Bottom, clip = false),
        exit = slideOutVertically(tween(GymMotion.keypad)) { it } +
            shrinkVertically(tween(GymMotion.keypad), shrinkTowards = Alignment.Bottom, clip = false),
    ) { Box(Modifier.graphicsLayer { translationY = offset }) { content() } }
}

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
    val icon: String? = null,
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
    val d = WorkoutEntryDesign
    val maxHeight = (LocalConfiguration.current.screenHeightDp / 10).coerceIn(44, 64)
    val height = (options["keyHeight"]?.toIntOrNull() ?: d.keypadDefaultHeight).coerceIn(44, maxHeight).dp
    val haptics = LocalHapticFeedback.current
    val resources = currentGymResources()
    fun number(s: String) = Key(s, action = digit?.let { a -> { a(s) } })
    fun adjust(value: Double, large: Boolean): Key {
        val absolute = kotlin.math.abs(value)
        val sign = if (value < 0) "−" else "+"
        val label = sign + if (large || absolute != 1.0) labelAmount(absolute) else ""
        val description = resources.getString(if (value < 0) R.string.key_subtract else R.string.key_add, labelAmount(absolute))
        return Key(label, description = description, repeat = true, action = increment?.let { a -> { a(value) } })
    }
    val rows = listOf(
        listOf(number("1"), number("2"), number("3"),
            Key("‹", description = resources.getString(R.string.key_previous_field), action = move?.let { a -> { a(-1) } }),
            Key("›", description = resources.getString(R.string.key_next_field), action = move?.let { a -> { a(1) } })),
        listOf(number("4"), number("5"), number("6"), adjust(-amounts.small, false), adjust(amounts.small, false)),
        listOf(number("7"), number("8"), number("9"), adjust(-amounts.large, true), adjust(amounts.large, true)),
        listOf(Key(if (weight) "." else "", description = resources.getString(R.string.key_decimal), action = if (weight) digit?.let { a -> { a(".") } } else null),
            number("0"), Key("", icon = "backspace", description = resources.getString(R.string.key_erase), action = erase),
            Key("", icon = "check", description = resources.getString(R.string.confirm), span = 2f, confirm = true, action = confirm))
    )
    Surface(color = d.background) {
        Column(Modifier.fillMaxWidth().padding(d.keypadInset), verticalArrangement = Arrangement.spacedBy(d.keypadGap)) {
            rows.forEach { line ->
                RowWithConstraints(height, line, d.keypadGap) { key, modifier ->
                    val isAction = key.repeat || key.label in listOf("‹", "›")
                    val background = when {
                        key.confirm -> d.accent
                        isAction -> d.keypadActionBackground
                        else -> d.keypadNumberBackground
                    }
                    val ink = if (key.confirm) Color.Black else d.text
                    val size = if (!isAction) d.keypadDigit else if (key.label.length <= 3) d.keypadSymbol else d.keypadSymbol * .7f
                    val action = key.action?.let { click ->
                        {
                            if (options["haptics"] != "false") haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            click()
                        }
                    }
                    when {
                        key.repeat && action != null -> RepeatKey(key.label, key.description, action, modifier, size)
                        else -> Box(modifier.clip(RoundedCornerShape(d.keypadCorner)).background(background)
                            .then(if (action == null) Modifier else Modifier.clickable(role = Role.Button, onClick = action)
                                .semantics { contentDescription = key.description }),
                            contentAlignment = Alignment.Center) {
                            if (key.icon != null) EntryMark(key.icon, ink, Modifier.size(d.keypadIcon))
                            else Text(key.label, color = ink, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowWithConstraints(
    height: androidx.compose.ui.unit.Dp, keys: List<Key>, gap: androidx.compose.ui.unit.Dp,
    content: @Composable (Key, Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = (this.maxWidth - gap * 4) / 5
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            keys.forEach { key ->
                content(key, Modifier.width(width * key.span + gap * (key.span - 1f)).height(height))
            }
        }
    }
}

@Composable
private fun RepeatKey(label: String, description: String, action: () -> Unit, modifier: Modifier,
    size: androidx.compose.ui.unit.TextUnit,
) {
    val latestAction by rememberUpdatedState(action)
    val holdDelay = LocalViewConfiguration.current.longPressTimeoutMillis
    var pressed by remember { mutableStateOf(false) }
    val d = WorkoutEntryDesign
    Box(
        modifier.background(if (pressed) d.keypadPressed else d.keypadActionBackground, RoundedCornerShape(d.keypadCorner))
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
        Text(label, color = d.text, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

internal fun labelAmount(n: Double): String = n.toBigDecimal().stripTrailingZeros().toPlainString()
