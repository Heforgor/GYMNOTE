package com.gymnote.app.metrics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import java.time.LocalDate

private val d = StatsDesign

internal enum class RecentRange(val label: Int) {
    Month(R.string.stats_recent_30), Quarter(R.string.stats_recent_90),
    Year(R.string.stats_recent_year), All(R.string.stats_all_time);

    fun contains(date: LocalDate, today: LocalDate): Boolean {
        val start = when (this) {
            Month -> today.minusDays(29)
            Quarter -> today.minusDays(89)
            Year -> today.minusYears(1).plusDays(1)
            All -> LocalDate.MIN
        }
        return date in start..today
    }
}

internal fun LocalDate.statsDate(full: Boolean = false): String =
    if (full) "$year. $monthValue. $dayOfMonth." else "$monthValue. $dayOfMonth."

@Composable
internal fun DetailCard(modifier: Modifier = Modifier, inset: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(RoundedCornerShape(d.detailCorner)).background(d.detailCard)
        .then(if (inset) Modifier.padding(d.detailPadding) else Modifier),
        verticalArrangement = Arrangement.spacedBy(d.detailGap), content = content)
}

@Composable
internal fun DetailHeading(label: String, modifier: Modifier = Modifier) {
    Text(label, modifier, color = d.text, fontSize = d.heading, fontWeight = FontWeight.Bold, lineHeight = d.heading * 1.18f)
}

@Composable
internal fun DetailHeader(title: String, back: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = d.touch).padding(end = d.inset / 2),
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back, modifier = Modifier.size(d.touch)) {
            val label = gymString(R.string.back).removePrefix("‹ ")
            MenuIcon("back", d.text, Modifier.size(d.detailIcon).semantics { contentDescription = label })
        }
        DetailHeading(title, Modifier.weight(1f))
        trailing()
    }
}

@Composable
internal fun DetailValue(
    value: String, unit: String = "", unitColor: Color = d.lime, ink: Color = d.text,
    size: TextUnit = d.detailNumber, center: Boolean = false, unitRatio: Float = d.detailUnitRatio,
) {
    val measure = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = if (center) Alignment.Center else Alignment.CenterStart) {
        val width = with(LocalDensity.current) { this@BoxWithConstraints.maxWidth.roundToPx() }
        val line = remember(value, unit, width, measure, style, ink, unitColor, size, unitRatio) {
            var font = size
            fun make() = buildAnnotatedString {
                withStyle(SpanStyle(color = ink, fontSize = font)) { append(value) }
                if (value != "—" && unit.isNotBlank()) {
                    withStyle(SpanStyle(color = unitColor, fontSize = font * unitRatio)) { append(" "); append(unit) }
                }
            }
            var result = make()
            while (font.value > d.detailMinNumber.value && measure.measure(result, style, softWrap = false).size.width > width) {
                font = (font.value - 1).sp
                result = make()
            }
            result
        }
        Text(line, style = style, maxLines = 1, softWrap = false)
    }
}

@Composable
internal fun StatTile(
    label: String, value: String, unit: String, modifier: Modifier = Modifier, icon: String? = null, accent: Color = d.lime,
    emphasized: Boolean = false, note: String? = null,
    valueColor: Color = if (emphasized) d.lime else d.text,
) {
    Column(modifier.heightIn(min = if (icon == null) d.tileHeight else d.iconTileHeight)
        .clip(RoundedCornerShape(d.detailCorner)).background(if (emphasized) d.detailNested else d.detailCard)
        .padding(d.detailPadding), verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
        if (icon != null) MenuIcon(icon, accent, Modifier.size(d.detailIcon))
        Text(label, color = d.muted, fontSize = d.axis, fontWeight = FontWeight.SemiBold)
        DetailValue(value, unit, unitColor = accent, ink = valueColor)
        if (note != null) Text(note, color = d.muted, fontSize = d.axis)
    }
}

@Composable
internal fun DetailArrow(ink: Color = d.muted, up: Boolean = false) {
    Canvas(Modifier.size(d.detailArrow)) {
        val path = Path().apply {
            val from = if (up) .64f else .36f
            val to = 1f - from
            moveTo(size.width * .22f, size.height * from)
            lineTo(center.x, size.height * to)
            lineTo(size.width * .78f, size.height * from)
        }
        drawPath(path, ink, style = Stroke(d.detailStroke.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
internal fun DetailSelector(label: String, open: () -> Unit) {
    TextButton(onClick = open, contentPadding = PaddingValues(horizontal = d.detailGap)) {
        Text(label, color = d.lime, fontSize = d.body, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(d.detailGap))
        DetailArrow()
    }
}

@Composable
internal fun DetailChoices(
    title: String, options: List<String>, current: Int, close: () -> Unit,
    highlightSelectedLabel: Boolean = false, visible: Boolean = true, choose: (Int) -> Unit,
) {
    EntryOptionSheet(title, close, visible = visible) {
        SimpleChoiceRows(options, current, highlightSelectedLabel, visible, choose = choose)
    }
}

@Composable
internal fun SimpleChoiceRows(
    options: List<String>, current: Int, highlightSelectedLabel: Boolean = false,
    visible: Boolean = true, trailing: (@Composable (Int) -> Unit)? = null, choose: (Int) -> Unit,
) {
    Column(Modifier.selectableGroup()) {
        options.forEachIndexed { i, label ->
            Row(Modifier.fillMaxWidth().padding(end = if (trailing != null) d.inset else 0.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = d.sheetRow)
                    .selectable(current == i, enabled = visible, role = Role.RadioButton) { choose(i) }
                    .padding(horizontal = d.inset),
                    horizontalArrangement = Arrangement.spacedBy(d.detailPadding),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(current == i, onClick = null, colors = RadioButtonDefaults.colors(
                        selectedColor = d.lime, unselectedColor = d.text))
                    Text(label, color = if (highlightSelectedLabel && current == i) d.lime else d.text,
                        fontSize = d.body, fontWeight = FontWeight.Medium)
                }
                trailing?.invoke(i)
            }
        }
    }
}
