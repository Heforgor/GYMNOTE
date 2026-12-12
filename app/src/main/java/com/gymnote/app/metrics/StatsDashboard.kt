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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.training.EntryMark
import com.gymnote.app.training.WorkoutAnatomy
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val d = StatsDesign
internal const val STATS_DASHBOARD_LIST_TAG = "stats-dashboard-list"

@Composable
fun StatsScreen(db: GymDatabase, onEnterWeight: (String) -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf("") }
    val scrollState = rememberLazyListState()
    val detailsState = rememberSaveableStateHolder()
    val savedGrowthWeeks by remember(db) { db.dao().settingValue(GROWTH_WEEKS_KEY) }.collectAsStateWithLifecycle(null)
    val growthWeeks = growthWeeksPreference(savedGrowthWeeks)
    val write = WriteAction()
    val back: () -> Unit = {
        page = when {
            page.startsWith("bigThree/") -> "bigThree"
            page.startsWith("exerciseGrowth/") -> "exerciseGrowth"
            else -> ""
        }
    }
    BackHandler(page.isNotEmpty(), back)
    ScreenMotion(page, Modifier.fillMaxSize(), direction = { old, new ->
        if (new.isEmpty() || old.startsWith("$new/")) -1 else 1
    }) { screen ->
        when (screen) {
            "summary" -> DetailedStats(db, back)
            "exercise" -> ExerciseStatsPage(db, back, onEnterWeight)
            "records" -> PersonalRecordsPage(db, back)
            "exerciseGrowth" -> detailsState.SaveableStateProvider("exerciseGrowth") {
                ExerciseGrowthPage(db, back, growthWeeks, selectWeeks = { weeks ->
                    write { db.dao().save(Setting(GROWTH_WEEKS_KEY, weeks.toString())) }
                }) { page = "exerciseGrowth/$it" }
            }
            "bigThree" -> detailsState.SaveableStateProvider("bigThree") {
                BigThreePage(db, back = { page = "" }) { page = "bigThree/$it" }
            }
            else -> if (screen.startsWith("bigThree/")) {
                ExerciseStatsPage(db, { page = "bigThree" }, onEnterWeight, screen.substringAfter("bigThree/"))
            } else if (screen.startsWith("exerciseGrowth/")) {
                ExerciseStatsPage(db, back, onEnterWeight, screen.substringAfter("exerciseGrowth/"))
            } else StatsDashboard(db, scrollState, growthWeeks) { page = it }
        }
    }
}

@Composable
private fun StatsDashboard(db: GymDatabase, scrollState: androidx.compose.foundation.lazy.LazyListState,
    growthWeeks: Int, open: (String) -> Unit,
) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val instances by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val options = LocalOptions.current
    val secondary = options["includeSecondary"] != "false"
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var minuteTick by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val time = ZonedDateTime.now()
                minuteTick = time
                delay(60_000L - time.second * 1000L - time.nano / 1_000_000)
            }
        }
    }
    val rows = remember(workouts, instances, sets, options["includeWarmup"], options["includeDrop"]) {
        lifts(workouts, instances, sets, options["includeWarmup"] == "true", options["includeDrop"] != "false")
    }
    val setLifts = remember(workouts, instances, sets) { lifts(workouts, instances, sets, warmup = false, drop = true) }
    val now = remember(rows, setLifts, minuteTick) { ZonedDateTime.now() }
    val zone = now.zone
    val prepared = remember(rows, zone, secondary) { prepareStatsRecords(rows, zone, secondary) }
    val preparedSets = remember(setLifts, zone) {
        prepareStatsRecords(setLifts, zone, includeSecondary = false, includeTimedHolds = true)
    }
    val records = rememberVisibleStatsRecords(prepared, now)
    val setRecords = rememberVisibleStatsRecords(preparedSets, now)
    val locale = if (options["language"] == "en") Locale.ENGLISH else Locale.KOREAN
    val format = remember(locale) {
        resultNumberFormat(locale)
    }
    val shortDay = remember(locale) {
        (0..6).map { DayOfWeek.SUNDAY.plus(it.toLong()).getDisplayName(TextStyle.NARROW, locale) }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(d.background).testTag(STATS_DASHBOARD_LIST_TAG), state = scrollState,
        contentPadding = PaddingValues(start = d.inset, end = d.inset, top = d.chartGap, bottom = d.sectionGap),
    ) {
        item(key = "fatigue") {
            Column(verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
                Text(gymString(R.string.statistics), color = d.text, fontSize = d.title, fontWeight = FontWeight.Bold)
                FatigueSection(records, now, recoveryReferenceHours(options[RECOVERY_REFERENCE_HOURS]), secondary, locale)
            }
        }
        item(key = "exerciseGrowth") {
            Spacer(Modifier.height(d.sectionGap))
            ExerciseGrowthSummary(db, workouts, instances, sets, options, now.toLocalDate(), growthWeeks) { open("exerciseGrowth") }
        }
        item(key = "comparison") {
            Spacer(Modifier.height(d.chartGap))
            MuscleComparisonPages(setRecords, now, format, locale, includeDrop = options["includeDrop"] != "false")
        }
        item(key = "growth") {
            Spacer(Modifier.height(d.chartGap))
            WeeklySection(records, now, format, locale, shortDay)
        }
        item(key = "period") {
            Spacer(Modifier.height(d.sectionGap))
            PeriodSection(records, now.toLocalDate(), format, locale)
        }
        item(key = "radar") {
            Spacer(Modifier.height(d.sectionGap))
            RadarSection(records, now.toLocalDate(), format)
        }
        item(key = "details") {
            Spacer(Modifier.height(d.sectionGap))
            Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
                StatsLink(gymString(R.string.stats_more), gymString(R.string.stats_summary_hint), "goal") { open("summary") }
                StatsLink(gymString(R.string.stats_exercise_detail), gymString(R.string.stats_exercise_detail_hint), "chart") { open("exercise") }
                StatsLink(gymString(R.string.stats_records_detail), gymString(R.string.stats_records_hint), "trophy") { open("records") }
                StatsLink(gymString(R.string.big_three_title), gymString(R.string.big_three_hint), "dumbbell") { open("bigThree") }
            }
        }
    }
}

@Composable
private fun rememberVisibleStatsRecords(records: List<StatsRecord>, now: ZonedDateTime): List<StatsRecord> {
    val today = now.toLocalDate()
    val datedRecords = remember(records, today) { records.filter { it.date <= today } }
    val available = remember(datedRecords) { datedRecords.map { it.availableAt } }
    val thresholds = remember(available) { available.distinct().sorted() }
    val instant: Instant = now.toInstant()
    val boundary = thresholds.binarySearch(instant).let { if (it >= 0) it + 1 else -it - 1 }
    // Keep the original order and list identity until the date or eligibility changes.
    return remember(datedRecords, available, boundary) {
        if (boundary == thresholds.size) datedRecords
        else datedRecords.filterIndexed { index, _ -> available[index] <= instant }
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
            WorkoutAnatomy(loads, height = (this.maxWidth * d.anatomyRatio).coerceIn(d.minChart, d.maxChart), showNote = false)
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
internal fun StatsPagerDots(currentPage: Int, modifier: Modifier = Modifier) {
    val pageLabel = gymString(R.string.stats_swipe_page, currentPage + 1, 2)
    Row(modifier.height(18.dp).semantics { contentDescription = pageLabel },
        verticalAlignment = Alignment.CenterVertically) {
        repeat(2) { page ->
            Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(7.dp).background(if (currentPage == page) d.lime else d.muted, CircleShape))
            }
        }
    }
}

@Composable
private fun MuscleComparisonPages(setRecords: List<StatsRecord>, now: ZonedDateTime,
    format: NumberFormat, locale: Locale, includeDrop: Boolean,
) {
    var monthly by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPagerState { 2 }
    val volumeCutoff = if (monthly) now else now.toLocalDate().atStartOfDay(now.zone)
    val volumes = remember(setRecords, volumeCutoff, monthly, includeDrop) {
        comparisonVolumes(setRecords, now, monthly, includeDrop)
    }
    val labels = StatsMuscle.entries.map { gymString(it.label) }
    val volumeLegend = listOf(gymString(R.string.stats_increase) to d.green, gymString(R.string.stats_decrease) to d.red)
    Column {
        HorizontalPager(pager, modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top) { page ->
            if (page == 0) {
                val kFormat = remember(locale) { resultNumberFormat(locale, grouping = false) }
                Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
                    StatsHeading(gymString(if (monthly) R.string.stats_this_month else R.string.stats_this_week))
                    VolumeComparisonSummary(volumes, labels, format, locale)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { PeriodToggle(monthly) { monthly = it } }
                    ChangePlot(volumes, labels, weekly = !monthly, formatK = { kFormat.formatResult(it / 1000) + "k" })
                    ChartLegend(volumeLegend)
                }
            } else MuscleSetPage(setRecords, now, format, monthly, labels) { monthly = it }
        }
        StatsPagerDots(pager.currentPage, Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun MuscleSetPage(records: List<StatsRecord>, now: ZonedDateTime, format: NumberFormat,
    monthly: Boolean, labels: List<String>, onPeriodChange: (Boolean) -> Unit,
) {
    val totals = remember(records, now.toLocalDate(), monthly) { muscleSetTotals(records, now, monthly) }
    var help by remember { mutableStateOf(false) }
    val helpTitle = gymString(R.string.stats_set_help_title)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { PeriodToggle(monthly, onPeriodChange) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(gymString(R.string.stats_sets_page), Modifier.weight(1f), color = d.text,
                fontSize = (d.heading.value + 2).sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = { help = true }) {
                EntryMark("info", d.muted, Modifier.size(17.dp).semantics { contentDescription = helpTitle })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = (d.body.value + 1).sp, lineHeight = ((d.body.value + 1).sp) * 1.2f, fontWeight = FontWeight.Normal)
            Text(gymString(if (monthly) R.string.stats_month_set_total else R.string.stats_week_set_total),
                Modifier.weight(1f), color = Color(0xFF999999), style = style)
            Text(gymString(R.string.stats_set_quantity, format.format(totals.completed)), color = d.lime,
                style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        MuscleSetPlot(totals.byPart, labels, { gymString(R.string.stats_set_quantity, format.formatResult(it)) })
        ChartLegend(listOf(gymString(R.string.stats_primary_set_legend) to d.lime), topPadding = 12.dp,
            labelColor = d.muted, labelWeight = FontWeight.Normal)
    }
    if (help) MuscleSetHelp { help = false }
}

@Composable
private fun MuscleSetHelp(close: () -> Unit) {
    val gold = Color(0xFFE8C567)
    val charcoal = Color(0xFF191B1A)
    val info = Color(0xFFBBBBBB)
    AlertDialog(onDismissRequest = close, title = { Text(gymString(R.string.stats_set_help_title)) },
        containerColor = charcoal, titleContentColor = d.text, textContentColor = d.text,
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(gymString(R.string.stats_set_help_weekly), color = info, style = MaterialTheme.typography.labelMedium)
                val cards = listOf(
                    Triple(R.string.stats_set_range_low, R.string.stats_set_help_low, info),
                    Triple(R.string.stats_set_range_mid, R.string.stats_set_help_mid, d.lime),
                    Triple(R.string.stats_set_range_high, R.string.stats_set_help_high, gold),
                )
                for ((range, detail, ink) in cards) {
                    Column(Modifier.fillMaxWidth().background(Color(0xFF272927), RoundedCornerShape(d.corner))
                        .padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(gymString(range), color = ink, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        Text(gymString(detail), color = d.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(gymString(R.string.stats_set_help_context), color = info, style = MaterialTheme.typography.bodySmall)
                Text(gymString(R.string.stats_set_help_method), color = info, style = MaterialTheme.typography.bodySmall)
                Column {
                    for (source in listOf(R.string.stats_set_help_acsm, R.string.stats_set_help_pelland)) {
                        Text("• ${gymString(source)}", color = Color(0xFF929292), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(gymString(R.string.confirm), color = d.lime) } })
}

@Composable
private fun VolumeComparisonSummary(volumes: List<MuscleVolumeComparison>, labels: List<String>,
    format: NumberFormat, locale: Locale,
) {
    val deltas = volumes.map { it.change }
    val increase = deltas.indices.filter { deltas[it] > 0 }.maxByOrNull { deltas[it] }
    val decrease = deltas.indices.filter { deltas[it] < 0 }.minByOrNull { deltas[it] }
    val unit = gymString(R.string.stats_kg)
    Column(verticalArrangement = Arrangement.spacedBy(d.contentGap)) {
        for (i in listOfNotNull(increase, decrease)) {
            val positive = deltas[i] > 0.0
            val amount = gymString(R.string.stats_quantity, format.formatResult(abs(deltas[i])), unit)
            val name = labels[i]
            val particle = if (locale != Locale.KOREAN) "" else if ((name.last().code - 0xAC00) % 28 == 0) "를" else "을"
            val change = gymString(if (positive) R.string.stats_amount_more else R.string.stats_amount_less, amount)
            SummaryText(if (positive) R.string.stats_comparison_gain else R.string.stats_comparison_loss,
                name to d.bodyPart, change to if (positive) d.green else d.red, particle to d.text)
        }
        if (increase == null && decrease == null) {
            Text(gymString(R.string.stats_no_change), color = d.muted, fontSize = d.body)
        }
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
    fun quantity(value: Double) = "${format.formatResult(value)} $unit"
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
            gymString(R.string.stats_last_week_legend) to d.previousWeekOrange))
    }
}

@Composable
private fun PeriodSection(records: List<StatsRecord>, today: LocalDate, format: NumberFormat, locale: Locale) {
    var part by rememberSaveable { mutableIntStateOf(-1) }
    var metricIndex by rememberSaveable { mutableIntStateOf(0) }
    var count by rememberSaveable { mutableIntStateOf(6) }
    var monthly by rememberSaveable { mutableStateOf(false) }
    val group = StatsMuscle.entries.getOrNull(part)
    val metric = StatsMetric.entries[metricIndex]
    val periods = remember(records, today, part, metric, count, monthly) {
        periodTrend(records, today, count, monthly, metric, group)
    }
    val unit = gymString(metric.unit)
    fun quantity(value: Double) = "${format.formatResult(value)} $unit"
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
        PeriodPlot(periods, labels, format::format, ::quantity)
        ChartLegend(listOf(gymString(R.string.stats_average) to d.red), dashed = true)
    }
}

@Composable
private fun RadarSection(records: List<StatsRecord>, today: LocalDate, format: NumberFormat) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var detail by rememberSaveable { mutableStateOf(false) }
    var breakdown by rememberSaveable { mutableStateOf(false) }
    val options = LocalOptions.current
    val days = listOf(7L, 30L, 90L)
    val firstDay = days.getOrNull(index)?.let { today.minusDays(it - 1) }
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
                        Text(gymString(R.string.stats_quantity, format.formatResult(series[m][i]), gymString(metric.unit)),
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
private fun ChartLegend(entries: List<Pair<String, Color>>, dashed: Boolean = false, topPadding: androidx.compose.ui.unit.Dp = d.contentGap,
    labelColor: Color = d.text, labelWeight: FontWeight = FontWeight.SemiBold,
) {
    Row(Modifier.fillMaxWidth().padding(top = topPadding),
        horizontalArrangement = Arrangement.spacedBy(d.legendGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        entries.forEach { (label, color) ->
            Row(horizontalArrangement = Arrangement.spacedBy(d.contentGap / 2), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(d.legendLine, d.contentGap)) {
                    drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), d.lineWidth.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(d.dash.toPx() / 2, d.dash.toPx() / 2)) else null)
                }
                Text(label, color = labelColor, fontSize = d.legend, fontWeight = labelWeight)
            }
        }
    }
}
