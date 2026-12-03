package com.gymnote.app.metrics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.room.withTransaction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun Double.fmt(digits: Int = 1): String {
    if (!isFinite()) return "—"
    return String.format(Locale.US, "%." + digits + "f", this).let { if (digits == 0) it else it.trimEnd('0').trimEnd('.') }
}
internal fun String.number() = trim().toDoubleOrNull()?.takeIf { it.isFinite() }
internal fun String.positive() = number()?.takeIf { it > 0 }
internal fun dateOrNull(s: String) = runCatching { LocalDate.parse(s) }.getOrNull()

@Composable
internal fun settings(db: GymDatabase): Map<String, String> {
    val values by remember(db) { db.dao().settings() }.collectAsState(emptyList())
    return remember(values) { values.associate { it.key to it.value } }
}

@Composable
internal fun WriteAction(): (suspend () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    if (error != null) AlertDialog(onDismissRequest = { error = null }, title = { Text("저장 오류") },
        text = { Text(error!!) }, confirmButton = { TextButton(onClick = { error = null }) { Text("확인") } })
    return { save -> scope.launch {
        try { save() } catch (e: CancellationException) { throw e } catch (_: Exception) {
            error = "저장하지 못했습니다. 입력값과 기기의 저장 공간을 확인하고 다시 시도해 주세요."
        }
    }; Unit }
}

@Composable
internal fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
internal fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
internal fun Hint(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
internal fun LineItem(label: String, value: String, action: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().then(if (action != null) Modifier.clickable(onClick = action) else Modifier)
        .heightIn(min = if (action != null) 48.dp else 30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun Choices(items: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { title ->
            FilterChip(selected = title == selected, onClick = { onSelect(title) }, label = { Text(title) })
        }
    }
}

@Composable
internal fun Selector(label: String, value: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        LineItem(label, (options.firstOrNull { it.first == value }?.second ?: "선택") + " ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 400.dp)) {
            options.forEach { (key, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { open = false; onSelect(key) })
            }
        }
    }
}
@Composable
internal fun Field(label: String, value: String, onValue: (String) -> Unit, numeric: Boolean = false) {
    OutlinedTextField(value, onValue, Modifier.fillMaxWidth().padding(vertical = 2.dp), singleLine = true,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text))
}

@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        content = content)
}

@Composable
internal fun PeriodControl(db: GymDatabase, prefs: Map<String, String>, prefix: String, default: String): Dates {
    val today = LocalDate.now()
    val weekStart = if (prefs["weekStart"] == "Sunday") DayOfWeek.SUNDAY else DayOfWeek.MONDAY
    val name = prefs["${prefix}Period"] ?: default
    val from = prefs["${prefix}First"] ?: today.withDayOfMonth(1).toString()
    val to = prefs["${prefix}Last"] ?: today.toString()
    var choosing by remember { mutableStateOf(false) }
    var first by remember(from) { mutableStateOf(from) }
    var last by remember(to) { mutableStateOf(to) }
    val save = WriteAction()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Selector("기간", name, periods.map { it to it }) {
                if (it == "직접 지정") choosing = true else save { db.dao().save(Setting("${prefix}Period", it)) }
            }
        }
        if (name == "직접 지정") TextButton(onClick = { choosing = true }) { Text("변경") }
    }
    if (choosing) {
        val a = dateOrNull(first)
        val b = dateOrNull(last)
        AlertDialog(onDismissRequest = { choosing = false }, title = { Text("조회 기간") },
            text = { Column { Field("시작일 YYYY-MM-DD", first, { first = it }); Field("종료일 YYYY-MM-DD", last, { last = it }) } },
            confirmButton = { TextButton(enabled = a != null && b != null && a <= b, onClick = {
                save {
                    db.withTransaction {
                        db.dao().save(Setting("${prefix}First", first))
                        db.dao().save(Setting("${prefix}Last", last))
                        db.dao().save(Setting("${prefix}Period", "직접 지정"))
                    }
                    choosing = false
                }
            }) { Text("조회") } }, dismissButton = { TextButton(onClick = { choosing = false }) { Text("취소") } })
    }
    return runCatching { dates(name, today, weekStart, from, to) }.getOrElse { Dates(today, today) }
}

@Composable
internal fun Trend(title: String, points: List<Pair<String, Double?>>, unit: String, bars: Boolean = false) {
    Label(title)
    val values = points.mapNotNull { it.second?.takeIf(Double::isFinite) }
    if (values.isEmpty()) { Hint("표시할 측정값이 없습니다."); return }
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val high = values.max().coerceAtLeast(0.0)
    val low = if (bars) 0.0 else values.min()
    val span = (high - low).takeIf { it > 0 } ?: 1.0
    Hint("${low.fmt()}–${high.fmt()} $unit")
    Canvas(Modifier.fillMaxWidth().height(98.dp).semantics {
        contentDescription = "$title, ${points.size}개 지점, 범위 ${low.fmt()}에서 ${high.fmt()} $unit"
    }) {
        val inset = 5.dp.toPx()
        val w = size.width - 2 * inset
        val h = size.height - 2 * inset
        for (level in 0..2) {
            val y = inset + h * level / 2
            drawLine(grid, Offset(inset, y), Offset(size.width - inset, y))
        }
        var previous: Offset? = null
        points.forEachIndexed { i, (_, value) ->
            if (value == null || !value.isFinite()) { previous = null; return@forEachIndexed }
            val x = inset + w * (i + 0.5f) / points.size
            val y = inset + h * (1 - ((value - low) / span).toFloat())
            val p = Offset(x, y)
            if (bars) {
                val width = (w / points.size * .58f).coerceAtMost(22.dp.toPx())
                drawRect(color, Offset(x - width / 2, y), Size(width, (inset + h - y).coerceAtLeast(1f)))
            } else {
                previous?.let { drawLine(color, it, p, strokeWidth = 2.dp.toPx()) }
                drawCircle(color, 2.5.dp.toPx(), p)
            }
            previous = p
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Hint(points.first().first); Hint(points.last().first)
    }
}
