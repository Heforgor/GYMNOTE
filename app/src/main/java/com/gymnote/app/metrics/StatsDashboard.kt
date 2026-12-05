package com.gymnote.app.metrics

import androidx.activity.compose.BackHandler
import com.gymnote.app.ui.ScreenMotion
import com.gymnote.app.ui.GraphMotion
import com.gymnote.app.ui.GymMotion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.training.WorkoutAnatomy
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val d = StatsDesign

@Composable
fun StatsScreen(db: GymDatabase, onEnterWeight: (String) -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf("") }
    val scrollState = rememberLazyListState()
    val back: () -> Unit = { page = "" }
    BackHandler(page.isNotEmpty(), back)
    ScreenMotion(page, Modifier.fillMaxSize(), direction = { _, new -> if (new.isEmpty()) -1 else 1 }) { screen ->
        when (screen) {
            "summary" -> DetailedStats(db, back)
            "exercise" -> ExerciseStatsPage(db, back, onEnterWeight)
            "records" -> PersonalRecordsPage(db, back)
            else -> StatsDashboard(db, scrollState) { page = it }
        }
    }
}

@Composable
private fun StatsDashboard(db: GymDatabase, scrollState: androidx.compose.foundation.lazy.LazyListState, open: (String) -> Unit) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val instances by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val options = LocalOptions.current
    val secondary = options["includeSecondary"] != "false"
    var minuteTick by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val time = ZonedDateTime.now()
            minuteTick = time
            delay(60_000L - time.second * 1000L - time.nano / 1_000_000)
        }
    }
    val rows = remember(workouts, instances, sets, options["includeWarmup"], options["includeDrop"]) {
        lifts(workouts, instances, sets, options["includeWarmup"] == "true", options["includeDrop"] != "false")
    }
    val now = remember(rows, minuteTick) { ZonedDateTime.now() }
    val records = remember(rows, now, secondary) { statsRecords(rows, now, secondary) }
    val locale = if (options["language"] == "en") Locale.ENGLISH else Locale.KOREAN
    val format = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    }
    val shortDay = (0..6).map { DayOfWeek.SUNDAY.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale) }

    LazyColumn(
        Modifier.fillMaxSize().background(d.background), state = scrollState,
        contentPadding = PaddingValues(start = d.inset, end = d.inset, top = d.chartGap, bottom = d.sectionGap),
        verticalArrangement = Arrangement.spacedBy(d.sectionGap),
    ) {
        item(key = "fatigue") {
            Column(verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
                Text(gymString(R.string.statistics), color = d.text, fontSize = d.title, fontWeight = FontWeight.Bold)
                FatigueSection(records, now, recoveryReferenceHours(options[RECOVERY_REFERENCE_HOURS]), secondary, locale)
            }
        }
        item(key = "comparison") { ComparisonSection(records, now, format, locale) }
        item(key = "growth") { WeeklySection(records, now, format, locale, shortDay) }
        item(key = "period") { PeriodSection(records, now, format, locale) }
        item(key = "radar") { RadarSection(records, now, format) }
        item(key = "details") {
            Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
                StatsLink(gymString(R.string.stats_more), gymString(R.string.stats_summary_hint), "goal") { open("summary") }
                StatsLink(gymString(R.string.stats_exercise_detail), gymString(R.string.stats_exercise_detail_hint), "chart") { open("exercise") }
                StatsLink(gymString(R.string.stats_records_detail), gymString(R.string.stats_records_hint), "trophy") { open("records") }
            }
        }
    }
}

@Composable
private fun StatsLink(title: String, hint: String, icon: String, open: () -> Unit) {
    DetailCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open)) {
        Row(Modifier.fillMaxWidth().heightIn(min = d.statsLinkContentHeight),
            horizontalArrangement = Arrangement.spacedBy(d.detailPadding), verticalAlignment = Alignment.CenterVertically) {
            MenuIcon(icon, d.lime, Modifier.size(d.detailIcon))
            Column(Modifier.weight(1f)) {
                Text(title, color = d.text, fontSize = d.body, fontWeight = FontWeight.Bold)
                Text(hint, color = d.muted, fontSize = d.axis, fontWeight = FontWeight.SemiBold)
            }
            MenuIcon("next", d.muted, Modifier.size(d.detailArrow))
        }
    }
}

@Composable
private fun StatsHeading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = d.text, fontSize = d.heading, fontWeight = FontWeight.Bold, lineHeight = d.heading * 1.18f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FatigueSection(records: List<StatsRecord>, now: ZonedDateTime, hours: Int, secondary: Boolean, locale: Locale) {
    val sessions = remember(records, secondary) { fatigueSessions(records, secondary) }
    val nowInstant = now.toInstant()
    val recentStart = nowInstant.minus(Duration.ofHours(d.fatigueLookbackHours))
    val lastKnown = sessions.asReversed().firstNotNullOfOrNull { it.end }
    val start = if (lastKnown == null) recentStart else minOf(lastKnown, recentStart)
    val minMinutes = Duration.between(nowInstant, start).toMinutes().toFloat()
    var offset by rememberSaveable(hours) { mutableFloatStateOf(0f) }
    val clamped = offset.coerceIn(minMinutes, hours * 60f)
    val at = nowInstant.plus(Duration.ofMinutes(clamped.roundToInt().toLong()))
    val selected = at.atZone(now.zone)
    val loads = remember(sessions, at, hours) { fatigueAt(sessions, at, hours) }
    val latest = remember(sessions, at, selected.toLocalDate()) {
        sessions.lastOrNull { it.end?.let { end -> end <= at } ?: (it.date < selected.toLocalDate()) }
    }
    val pattern = if (locale == Locale.KOREAN) "yyyy년 M월 d일 (E) HH:mm" else "EEE, MMM d, yyyy HH:mm"
    val dateTime = remember(selected, locale) { DateTimeFormatter.ofPattern(pattern, locale).format(selected) }

    Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
        StatsHeading(gymString(R.string.stats_fatigue))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = d.contentGap)) {
            WorkoutAnatomy(loads, height = (maxWidth * d.anatomyRatio).coerceIn(d.minChart, d.maxChart), showNote = false)
        }
        Text(latest?.title ?: gymString(R.string.stats_no_workout), Modifier.fillMaxWidth(),
            color = d.text, fontSize = d.body, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(dateTime, Modifier.fillMaxWidth(), color = d.text, fontSize = d.body,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        val sliderLabel = gymString(R.string.stats_fatigue_date)
        Slider(value = clamped, onValueChange = { offset = it }, valueRange = minMinutes..(hours * 60f),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = sliderLabel },
            colors = SliderDefaults.colors(thumbColor = d.lime, activeTrackColor = d.lime, inactiveTrackColor = d.divider),
            thumb = { Box(Modifier.size(d.fatigueThumb).background(d.lime, CircleShape)) })
        Text(gymString(R.string.stats_fatigue_help, hours), color = d.muted, fontSize = d.axis,
            lineHeight = d.axis * 1.28f, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ComparisonSection(records: List<StatsRecord>, now: ZonedDateTime, format: NumberFormat, locale: Locale) {
    var monthly by rememberSaveable { mutableStateOf(false) }
    val deltas = remember(records, now, monthly) { comparisonChange(records, now, monthly) }
    val increase = deltas.indices.filter { deltas[it] > 0 }.maxByOrNull { deltas[it] }
    val decrease = deltas.indices.filter { deltas[it] < 0 }.minByOrNull { deltas[it] }
    val labels = StatsMuscle.entries.map { gymString(it.label) }
    val unit = gymString(R.string.stats_kg)
    val kFormat = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 3
            isGroupingUsed = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
        StatsHeading(gymString(if (monthly) R.string.stats_this_month else R.string.stats_this_week))
        for (i in listOfNotNull(increase, decrease)) {
            val positive = deltas[i] > 0.0
            val amount = gymString(R.string.stats_quantity, format.format(abs(deltas[i])), unit)
            val name = labels[i]
            val particle = if (locale != Locale.KOREAN) "" else if ((name.last().code - 0xAC00) % 28 == 0) "를" else "을"
            val change = gymString(if (positive) R.string.stats_amount_more else R.string.stats_amount_less, amount)
            SummaryText(if (positive) R.string.stats_comparison_gain else R.string.stats_comparison_loss,
                name to d.bodyPart, change to if (positive) d.green else d.red, particle to d.text)
        }
        if (increase == null && decrease == null) {
            Text(gymString(R.string.stats_no_change), color = d.muted, fontSize = d.body)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { PeriodToggle(monthly) { monthly = it } }
        GraphMotion(deltas) { values ->
            ChangePlot(values, labels, formatK = { value -> if (value == 0.0) "0.0k" else kFormat.format(value / 1000) + "k" })
        }
        ChartLegend(listOf(gymString(R.string.stats_increase) to d.green, gymString(R.string.stats_decrease) to d.red))
    }
}

@Composable
private fun WeeklySection(
    records: List<StatsRecord>, now: ZonedDateTime, format: NumberFormat, locale: Locale, labels: List<String>,
) {
    var part by rememberSaveable { mutableIntStateOf(-1) }
    var metricIndex by rememberSaveable { mutableIntStateOf(0) }
    val metric = StatsMetric.entries[metricIndex]
    val group = StatsMuscle.entries.getOrNull(part)
    val graph = remember(records, now, metric, group) { weeklyGrowth(records, now, metric, group) }
    val unit = gymString(metric.unit)
    fun quantity(value: Double) = "${format.format(value)} $unit"
    val today = graph.current.lastOrNull() ?: 0.0
    val diff = today - graph.previousAtSameTime
    val day = graph.weekday.getDisplayName(TextStyle.FULL, locale)
    Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
        StatsSelectors(part, metricIndex, { part = it }, { metricIndex = it })
        SummaryText(R.string.stats_current_week, quantity(today) to d.yellow)
        SummaryText(when {
            diff > 0 -> R.string.stats_week_gain
            diff < 0 -> R.string.stats_week_loss
            else -> R.string.stats_week_equal
        }, day to d.text, quantity(abs(diff)) to if (diff < 0) d.red else d.green)
        GraphMotion(graph) { WeeklyPlot(it, labels, ::quantity) }
        ChartLegend(listOf(gymString(R.string.stats_this_week_legend) to d.lime,
            gymString(R.string.stats_last_week_legend) to d.orange))
    }
}

@Composable
private fun PeriodSection(records: List<StatsRecord>, now: ZonedDateTime, format: NumberFormat, locale: Locale) {
    var part by rememberSaveable { mutableIntStateOf(-1) }
    var metricIndex by rememberSaveable { mutableIntStateOf(0) }
    var count by rememberSaveable { mutableIntStateOf(6) }
    var monthly by rememberSaveable { mutableStateOf(false) }
    val group = StatsMuscle.entries.getOrNull(part)
    val metric = StatsMetric.entries[metricIndex]
    val periods = remember(records, now.toLocalDate(), part, metric, count, monthly) {
        periodTrend(records, now.toLocalDate(), count, monthly, metric, group)
    }
    val unit = gymString(metric.unit)
    fun quantity(value: Double) = "${format.format(value)} $unit"
    val month = DateTimeFormatter.ofPattern("MMM", locale)
    val labels = periods.map { period ->
        if (monthly) month.format(period.start) else {
            val name = month.format(period.weekMonth)
            "$name\n${gymString(R.string.stats_week_number, period.weekIndex)}"
        }
    }
    val current = periods.last().value
    val diff = current - periods.map { it.value }.average()
    Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
        StatsSelectors(part, metricIndex, { part = it }, { metricIndex = it }, period = true)
        SummaryText(if (monthly) R.string.stats_current_month else R.string.stats_current_week, quantity(current) to d.yellow)
        SummaryText(when {
            diff > 0 -> R.string.stats_average_gain
            diff < 0 -> R.string.stats_average_loss
            else -> R.string.stats_average_equal
        }, quantity(abs(diff)) to if (diff < 0) d.red else d.green)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val counts = listOf(3, 6, 9, 12)
            StatsSegments(counts.map(Int::toString), counts.indexOf(count)) { count = counts[it] }
            PeriodToggle(monthly) { monthly = it }
        }
        GraphMotion(periods to labels) { (values, dates) -> PeriodPlot(values, dates, format::format, ::quantity) }
        ChartLegend(listOf(gymString(R.string.stats_average) to d.red), dashed = true)
    }
}

@Composable
private fun RadarSection(records: List<StatsRecord>, now: ZonedDateTime, format: NumberFormat) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var detail by rememberSaveable { mutableStateOf(false) }
    var breakdown by rememberSaveable { mutableStateOf(false) }
    val options = LocalOptions.current
    val days = listOf(7L, 30L, 90L)
    val firstDay = days.getOrNull(index)?.let { now.toLocalDate().minusDays(it - 1) }
    val rows = remember(records, firstDay) { if (firstDay == null) records else records.filter { it.date >= firstDay } }
    val series = remember(rows) { StatsMetric.entries.map { m -> StatsMuscle.entries.map { rows.total(m, it) } } }
    val colors = listOf(d.orange, d.green, d.blue)
    val labels = StatsMuscle.entries.map { gymString(if (it == StatsMuscle.Legs) R.string.stats_lower else it.label) }
    val title = gymString(R.string.stats_radar)
    Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
        StatsHeading(title)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(d.contentGap)) {
            (days.map { gymString(R.string.stats_days, it.toInt()) } + gymString(R.string.stats_all_time))
                .forEachIndexed { i, label ->
                    Text(label, Modifier.selectable(index == i, role = Role.RadioButton) { index = i }
                        .padding(vertical = d.contentGap, horizontal = d.contentGap / 2),
                        color = if (index == i) d.lime else d.muted, fontSize = d.legend, fontWeight = FontWeight.Bold)
                }
        }
        GraphMotion(series) { RadarPlot(it, colors, labels, title) }
        ChartLegend(StatsMetric.entries.map { gymString(it.legend) }.zip(colors))
        TextButton(onClick = { detail = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(gymString(R.string.stats_radar_detail), color = d.lime, fontSize = d.body, fontWeight = FontWeight.SemiBold)
        }
    }
    if (detail) EntryOptionSheet(gymString(R.string.stats_radar_detail), { detail = false }) {
        for ((i, label) in labels.withIndex()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = d.inset, vertical = d.contentGap)) {
                StatsHeading(label)
                StatsMetric.entries.forEachIndexed { m, metric ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(gymString(metric.legend), color = colors[m], fontSize = d.axis, fontWeight = FontWeight.SemiBold)
                        Text(gymString(R.string.stats_quantity, format.format(series[m][i]), gymString(metric.unit)),
                            color = d.text, fontSize = d.axis)
                    }
                }
            }
        }
        TextButton(onClick = { detail = false; breakdown = true }, modifier = Modifier.padding(horizontal = d.inset)) {
            Text(gymString(R.string.stats_muscle_breakdown), color = d.lime)
        }
    }
    if (breakdown) {
        val unit = options["unit"].takeIf { it == "lb" } ?: "kg"
        val prior = if (firstDay == null || options["comparePeriod"] == "false") emptyList() else {
            val preceding = firstDay.minusDays(days[index])
            records.filter { it.date >= preceding && it.date < firstDay }.map { it.lift }
        }
        EntryOptionSheet(gymString(R.string.stats_muscle_breakdown), { breakdown = false }) {
            Column(Modifier.padding(horizontal = d.inset)) {
                MuscleStats(rows.map { it.lift }, prior, unit, options["includeSecondary"] != "false")
                if (options[SHOW_MUSCLE_RECOVERY] != "false") MuscleRecoveryPanel(records.map { it.lift }, options)
            }
        }
    }
}

@Composable
private fun StatsSelectors(part: Int, metric: Int, onPart: (Int) -> Unit, onMetric: (Int) -> Unit, period: Boolean = false) {
    var sheet by rememberSaveable { mutableStateOf("") }
    val parts = listOf(gymString(R.string.all)) + StatsMuscle.entries.map { gymString(it.label) }
    val metrics = StatsMetric.entries.map { gymString(it.label) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d.contentGap)) {
        if (period) StatsHeading(gymString(R.string.stats_period))
        StatsSelector(parts[part + 1], d.bodyPart) { sheet = "part" }
        StatsSelector(metrics[metric], d.blue) { sheet = "metric" }
    }
    StatsOptions(gymString(R.string.stats_part), parts, part + 1, { sheet = "" }, sheet == "part") {
        onPart(it - 1)
        sheet = ""
    }
    StatsOptions(gymString(R.string.stats_growth), metrics, metric, { sheet = "" }, sheet == "metric") {
        onMetric(it)
        sheet = ""
    }
}

@Composable
private fun StatsSelector(label: String, color: Color, open: () -> Unit) {
    TextButton(onClick = open, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = d.touch)) {
        Text(label, color = color, fontSize = d.heading, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(d.contentGap / 2))
        Canvas(Modifier.size(d.arrow)) {
            drawPath(Path().apply {
                moveTo(0f, size.height * .28f)
                lineTo(size.width, size.height * .28f)
                lineTo(center.x, size.height * .76f)
                close()
            }, d.muted)
        }
    }
}

@Composable
private fun StatsOptions(title: String, labels: List<String>, selected: Int, close: () -> Unit,
    visible: Boolean, choose: (Int) -> Unit,
) {
    EntryOptionSheet(title, close, visible = visible) {
        Column(Modifier.selectableGroup()) {
            labels.forEachIndexed { index, label ->
                val active = index == selected
                Row(Modifier.fillMaxWidth().heightIn(min = d.sheetRow)
                    .selectable(active, enabled = visible, role = Role.RadioButton) { choose(index) }
                    .padding(horizontal = d.inset),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d.chartGap)) {
                    RadioButton(active, onClick = null, colors = RadioButtonDefaults.colors(
                        selectedColor = d.lime, unselectedColor = d.text))
                    Text(label, color = d.text, fontSize = d.body, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun PeriodToggle(monthly: Boolean, change: (Boolean) -> Unit) =
    StatsSegments(listOf(gymString(R.string.stats_week), gymString(R.string.stats_month)), if (monthly) 1 else 0) {
        change(it == 1)
    }

@Composable
private fun StatsSegments(labels: List<String>, index: Int, choose: (Int) -> Unit) {
    val shape = RoundedCornerShape(d.corner)
    Row(Modifier.clip(shape).border(1.dp, d.divider, shape).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            if (i > 0) Spacer(Modifier.width(1.dp).height(d.selectorHeight).background(d.divider))
            Box(Modifier.heightIn(min = d.selectorHeight).widthIn(min = d.touch)
                .selectable(index == i, role = Role.RadioButton) { choose(i) }.padding(horizontal = d.contentGap / 2),
                contentAlignment = Alignment.Center) {
                val color by animateColorAsState(if (index == i) d.lime else d.text,
                    tween(GymMotion.tab), label = "Statistics selection")
                Text(label, fontSize = d.legend, fontWeight = FontWeight.Bold, color = color)
            }
        }
    }
}

private val statsMarker = Regex("@@([0-9]+)@@")

@Composable
private fun SummaryText(template: Int, vararg parts: Pair<String, Color>) {
    val markers = parts.indices.map { "@@${it}@@" }.toTypedArray()
    val wording = gymString(template, *markers)
    val line = buildAnnotatedString {
        var from = 0
        for (token in statsMarker.findAll(wording)) {
            append(wording.substring(from, token.range.first))
            val (text, color) = parts[token.groupValues[1].toInt()]
            withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(text) }
            from = token.range.last + 1
        }
        append(wording.substring(from))
    }
    Text(line, color = d.text, fontSize = d.body, fontWeight = FontWeight.Medium, lineHeight = d.body * 1.2f)
}

@Composable
private fun ChartLegend(entries: List<Pair<String, Color>>, dashed: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = d.contentGap),
        horizontalArrangement = Arrangement.spacedBy(d.legendGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        entries.forEach { (label, color) ->
            Row(horizontalArrangement = Arrangement.spacedBy(d.contentGap / 2), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(d.legendLine, d.contentGap)) {
                    drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), d.lineWidth.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(d.dash.toPx() / 2, d.dash.toPx() / 2)) else null)
                }
                Text(label, color = d.text, fontSize = d.legend, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
