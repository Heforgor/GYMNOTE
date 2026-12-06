package com.gymnote.app.metrics

import androidx.compose.foundation.background
import com.gymnote.app.ui.fadeOnChange
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.EntryOptionRow
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.training.NoteAttachment
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import java.time.LocalDate

private val d = StatsDesign

private enum class BodyMetric(val label: Int, val color: Color) {
    Weight(R.string.stats_body_weight, d.lime),
    Fat(R.string.body_fat, d.bodyYellow),
    Muscle(R.string.muscle_mass, d.bodyGreen);

    fun value(row: BodyRecord, unit: String): Double? = when (this) {
        Weight -> row.weightKg?.takeIf { it > 0 }?.let { FitnessMath.display(it, unit) }
        Fat -> row.fatPercent?.takeIf { it in 0.0..100.0 }
        Muscle -> row.muscleKg?.takeIf { it >= 0 }?.let { FitnessMath.display(it, unit) }
    }?.takeIf(Double::isFinite)

    fun unit(massUnit: String) = if (this == Fat) "%" else massUnit
}

@Composable
internal fun BodyRecords(db: GymDatabase, records: List<BodyRecord>, unit: String, edit: (String) -> Unit) {
    val options = LocalOptions.current
    val mode = when (options["bodyMode"]) { "표" -> 1; "카드" -> 2; else -> 0 }
    val range = when (options["bodyPeriod"]) {
        "최근 30일" -> RecentRange.Month
        "최근 90일" -> RecentRange.Quarter
        "1년" -> RecentRange.Year
        else -> RecentRange.All
    }
    val today = LocalDate.now()
    val items = remember(records, range, today) {
        records.asSequence().filter { it.deletedAt == null }
            .mapNotNull { row -> dateOrNull(row.date)?.takeIf { range.contains(it, today) }?.let { it to row } }
            .sortedWith(compareByDescending<Pair<LocalDate, BodyRecord>> { it.first }.thenByDescending { it.second.createdAt }).toList()
    }
    val write = WriteAction()
    var metricIndex by rememberSaveable { mutableIntStateOf(0) }
    var periods by rememberSaveable { mutableStateOf(false) }
    var inspected by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<BodyRecord?>(null) }
    val labels = listOf(R.string.stats_body_graph, R.string.stats_body_list, R.string.stats_body_grid)
    val marks = listOf("chart", "list", "grid")

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(d.inset),
        verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                DetailSelector(gymString(range.label)) { periods = true }
                val shape = RoundedCornerShape(d.corner)
                Row(Modifier.clip(shape).border(1.dp, d.divider, shape).selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically) {
                    labels.forEachIndexed { i, label ->
                        if (i > 0) Spacer(Modifier.width(1.dp).height(d.selectorHeight).background(d.divider))
                        val name = gymString(label)
                        Box(Modifier.size(width = d.touch, height = d.selectorHeight)
                            .selectable(mode == i, role = Role.RadioButton) {
                                val value = listOf("차트", "표", "카드")[i]
                                write { db.dao().save(Setting("bodyMode", value)) }
                            }.semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
                            MenuIcon(marks[i], if (mode == i) d.lime else d.muted, Modifier.size(d.detailIcon))
                        }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                BodyMetric.entries.forEachIndexed { index, metric ->
                    val latest = items.firstNotNullOfOrNull { metric.value(it.second, unit) }
                    DetailCard(Modifier.weight(1f).heightIn(min = d.bodyTileHeight)
                        .selectable(mode == 0 && metricIndex == index, role = Role.Button) {
                            metricIndex = index
                            if (mode != 0) write { db.dao().save(Setting("bodyMode", "차트")) }
                        }) {
                        Spacer(Modifier.weight(1f))
                        DetailValue(latest?.fmt() ?: "—", metric.unit(unit), unitColor = metric.color, center = true)
                        Text(gymString(metric.label), Modifier.fillMaxWidth(), color = d.muted, fontSize = d.axis,
                            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().fadeOnChange(mode, GymMotion.tab)) {
            when (mode) {
                0 -> {
                    val metric = BodyMetric.entries[metricIndex]
                    val points = items.asReversed().mapNotNull { (date, row) ->
                        metric.value(row, unit)?.let { Measurement(date, it) }
                    }
                    Column(Modifier.padding(top = d.chartGap), verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
                        DetailHeading("${gymString(metric.label)} (${metric.unit(unit)})")
                        MeasurementChart(points, metric.color, metric.unit(unit))
                        if (items.isNotEmpty()) TextButton(onClick = { inspected = items.first().second.id },
                            modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(gymString(R.string.stats_body_latest), color = d.lime, fontSize = d.axis)
                        }
                    }
                }
                1 -> if (items.isNotEmpty()) BodyTable(items, unit) { inspected = it }
                else -> if (items.isNotEmpty()) BodyGrid(items, unit) { inspected = it }
            }
            if (mode != 0 && items.isEmpty()) Text(gymString(R.string.body_range_empty), color = d.muted, fontSize = d.body)
            }
        }
    }
    DetailChoices(gymString(R.string.stats_recent), RecentRange.entries.map { gymString(it.label) },
        range.ordinal, { periods = false }, visible = periods) { i ->
        val value = listOf("최근 30일", "최근 90일", "1년", "전체")[i]
        periods = false
        write { db.dao().save(Setting("bodyPeriod", value)) }
    }
    records.firstOrNull { it.id == inspected && it.deletedAt == null }?.let { row ->
        EntryOptionSheet(dateOrNull(row.date)?.statsDate(true) ?: row.date, { inspected = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = d.inset, vertical = d.detailGap)) {
                BodySummary(row, unit)
                row.photo?.let { NoteAttachment(it) }
            }
            EntryOptionRow("pencil", gymString(R.string.edit)) { inspected = null; edit(row.id) }
            EntryOptionRow("trash", gymString(R.string.delete)) { inspected = null; deleting = row }
        }
    }
    deleting?.let { row ->
        Confirm(gymString(R.string.delete_body), gymString(R.string.trash_retention), { deleting = null }, {
            write { db.dao().save(row.copy(deletedAt = System.currentTimeMillis())); deleting = null }
        }, gymString(R.string.delete))
    }
}

@Composable
private fun BodyTable(items: List<Pair<LocalDate, BodyRecord>>, unit: String, inspect: (String) -> Unit) {
    val widths = listOf(d.bodyTableDate, d.bodyTableValue, d.bodyTableValue, d.bodyTableValue)
    val labels = listOf(gymString(R.string.stats_date)) + BodyMetric.entries.map { "${gymString(it.label)} (${it.unit(unit)})" }
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        BodyTableRow(labels, widths, heading = true)
        for ((date, record) in items) {
            BodyTableRow(listOf(date.statsDate(true)) + BodyMetric.entries.map { it.value(record, unit)?.fmt() ?: "—" },
                widths, heading = false) { inspect(record.id) }
        }
    }
}

@Composable
private fun BodyTableRow(
    values: List<String>, widths: List<androidx.compose.ui.unit.Dp>, heading: Boolean, click: (() -> Unit)? = null,
) {
    Row(Modifier.width(widths.reduce { sum, width -> sum + width }).heightIn(min = d.touch)
        .then(if (click != null) Modifier.clickable(role = Role.Button, onClick = click) else Modifier),
        verticalAlignment = Alignment.CenterVertically) {
        values.forEachIndexed { i, value ->
            Text(value, Modifier.width(widths[i]).padding(horizontal = d.detailGap), color = if (heading) d.muted else d.text,
                fontSize = d.axis, fontWeight = if (heading) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center)
        }
    }
    HorizontalDivider(Modifier.width(widths.reduce { sum, width -> sum + width }), color = d.divider)
}

@Composable
private fun BodyGrid(items: List<Pair<LocalDate, BodyRecord>>, unit: String, inspect: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val cols = ((this.maxWidth + d.detailGap) / (d.bodyGridMin * fontScale + d.detailGap)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
            items.chunked(cols).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                    line.forEach { (date, row) ->
                        DetailCard(Modifier.weight(1f).clickable(role = Role.Button) { inspect(row.id) }) {
                            Text(date.statsDate(true), Modifier.fillMaxWidth(), color = d.muted, fontSize = d.axis,
                                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            BodyMetric.entries.forEach { metric ->
                                DetailValue(metric.value(row, unit)?.fmt() ?: "—", metric.unit(unit),
                                    unitColor = metric.color, size = d.body, center = true)
                            }
                        }
                    }
                    repeat(cols - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
