package com.gymnote.app.metrics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.R
import com.gymnote.app.data.Gym
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private val d = StatsDesign

internal data class DetailData(
    val records: List<Lift>, val sessions: List<Workout>, val gyms: List<Gym>, val prefs: Map<String, String>,
) {
    val place get() = prefs["statsPlace"].orEmpty()
    val unit get() = prefs["unit"].takeIf { it == "lb" } ?: "kg"
    val formula get() = prefs["formula"] ?: "Epley"
    fun mass(value: Double) = FitnessMath.display(value, unit)
}

@Composable
internal fun rememberDetailData(db: GymDatabase): DetailData {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val gyms by remember(db) { dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    val prefs = settings(db)
    val place = prefs["statsPlace"].orEmpty()
    val warmup = prefs["includeWarmup"] == "true"
    val drops = prefs["includeDrop"] != "false"
    val sessions = remember(workouts, place) {
        workouts.filter { it.status == "FINISHED" && it.deletedAt == null && (place.isEmpty() || it.gymId == place) }
    }
    val rows = remember(sessions, exercises, sets, warmup, drops) { lifts(sessions, exercises, sets, warmup, drops) }
    return DetailData(rows, sessions, gyms, prefs)
}

internal fun detailNumber(number: Double): String = NumberFormat.getNumberInstance().apply {
    maximumFractionDigits = 2
}.format(number)

@Composable
internal fun StatsPlace(db: GymDatabase, data: DetailData) {
    if (data.gyms.isNotEmpty()) {
        val write = WriteAction()
        Selector(gymString(R.string.gym), data.place,
            listOf("" to gymString(R.string.all_gyms)) + data.gyms.map { it.id to it.name }) {
            write { db.dao().save(Setting("statsPlace", it)) }
        }
    }
}

@Composable
internal fun DatedStatsPage(db: GymDatabase, data: DetailData, title: String, default: String,
    back: () -> Unit, content: @Composable ColumnScope.(Dates) -> Unit) {
    val prefs = data.prefs
    val today = LocalDate.now()
    val name = prefs["statsPeriod"] ?: default
    val from = prefs["statsFirst"] ?: today.withDayOfMonth(1).toString()
    val to = prefs["statsLast"] ?: today.toString()
    val period = remember(name, from, to, today, prefs["weekStart"]) {
        val weekStart = if (prefs["weekStart"] == "Sunday") DayOfWeek.SUNDAY else DayOfWeek.MONDAY
        runCatching { dates(name, today, weekStart, from, to) }.getOrElse { Dates(today, today) }
    }
    val write = WriteAction()
    var show by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(d.background)) {
        DetailHeader(title, back) { DetailSelector(optionLabel(name)) { show = true } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = d.inset, vertical = d.detailPadding),
            verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
            StatsPlace(db, data)
            content(period)
        }
    }
    DetailChoices(gymString(R.string.reporting_period), periods.map { optionLabel(it) }, periods.indexOf(name),
        { show = false }, visible = show) { index ->
        show = false
        val chosen = periods[index]
        if (chosen == "직접 지정") custom = true else write { db.dao().save(Setting("statsPeriod", chosen)) }
    }
    if (custom) {
        var first by rememberSaveable(from) { mutableStateOf(from) }
        var last by rememberSaveable(to) { mutableStateOf(to) }
        val start = dateOrNull(first)
        val end = dateOrNull(last)
        AlertDialog(onDismissRequest = { custom = false }, title = { Text(gymString(R.string.reporting_period)) },
            text = { Column { Field(gymString(R.string.from_date), first, { first = it }); Field(gymString(R.string.through_date), last, { last = it }) } },
            confirmButton = {
                TextButton(enabled = start != null && end != null && start <= end,
                    onClick = { write {
                        db.withTransaction {
                            db.dao().save(Setting("statsFirst", first))
                            db.dao().save(Setting("statsLast", last))
                            db.dao().save(Setting("statsPeriod", "직접 지정"))
                        }
                        custom = false
                    } }) { Text(gymString(R.string.view_results)) }
            }, dismissButton = { TextButton(onClick = { custom = false }) { Text(gymString(R.string.cancel)) } })
    }
}

@Composable
internal fun DetailedStats(db: GymDatabase, back: () -> Unit) {
    val data = rememberDetailData(db)
    val estimator = rememberWorkoutEnergyEstimator(db)
    DatedStatsPage(db, data, gymString(R.string.stats_more), "이번 주", back) { period ->
        val sessions = data.sessions.filter { it.date in period }
        val rows = data.records.filter { it.workout.date in period }
        val volume = rows.sumOf { it.volume }
        val energyEnabled = data.prefs[SHOW_WORKOUT_ENERGY] != "false"
        val energy = if (energyEnabled) sessions.mapNotNull(estimator::estimate) else emptyList()
        val count = gymString(R.string.stats_count_workouts)
        DetailHeading(gymString(R.string.workout_summary))
        Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                StatTile(gymString(R.string.workout_count), sessions.size.toString(), count, Modifier.weight(1f), "goal")
                StatTile(gymString(R.string.attendance), sessions.map { it.date }.distinct().size.toString(),
                    gymString(R.string.stats_count_days), Modifier.weight(1f), "calendar")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                StatTile(gymString(R.string.workout_duration), detailNumber((sessions.sumOf { it.elapsedMs } / 60_000L).toDouble()),
                    gymString(R.string.stats_count_minutes), Modifier.weight(1f), "time")
                StatTile(gymString(R.string.stats_estimated_calories), energy.takeIf { it.isNotEmpty() }?.sum()?.fmt(0) ?: "—",
                    "kcal", Modifier.weight(1f), "fire", d.bodyYellow)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                StatTile(gymString(R.string.completed_sets), detailNumber(rows.size.toDouble()),
                    gymString(R.string.stats_count_sets), Modifier.weight(1f), "list")
                StatTile(gymString(R.string.repetition_count), detailNumber(rows.sumOf { (it.set.reps ?: 0).toLong() }.toDouble()),
                    gymString(R.string.stats_count_reps), Modifier.weight(1f), "dumbbell")
            }
            if (energyEnabled) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(gymString(R.string.energy_coverage, energy.size, sessions.size), Modifier.weight(1f),
                    color = d.muted, fontSize = d.axis)
                WorkoutEnergyMethod()
            }
        }
        DetailCard(Modifier.fillMaxWidth()) {
            Text(gymString(R.string.training_volume), color = d.muted, fontSize = d.body, fontWeight = FontWeight.Bold)
            DetailValue(detailNumber(data.mass(volume)), data.unit, size = d.detailNumber * 1.16f)
            if (data.prefs["comparePeriod"] != "false") {
                val preceding = period.preceding()
                val prior = preceding?.let { range -> data.sessions.any { it.date in range }
                    .takeIf { it }?.let { data.records.filter { row -> row.workout.date in range }.sumOf { it.volume } } }
                val change = prior?.let { data.mass(volume - it) }
                HorizontalDivider(color = d.divider)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(gymString(R.string.stats_previous_same), Modifier.weight(1f), color = d.muted, fontSize = d.axis)
                    Text(if (change == null) gymString(R.string.compare_record_missing)
                        else (if (change > 0) "+" else "") + "${detailNumber(change)} ${data.unit}",
                        color = when { change == null || change == 0.0 -> d.muted; change > 0 -> d.green; else -> d.red },
                        fontSize = d.axis, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
            DetailHeading(gymString(R.string.trend_daily_volume))
            val totals = rows.groupBy { it.workout.date }.mapValues { (_, lifts) -> data.mass(lifts.sumOf { it.volume }) }
            val start = period.start
            val end = period.end ?: LocalDate.now()
            val dayCount = start?.let { ChronoUnit.DAYS.between(it, end) + 1 }
            val points = if (start != null && dayCount != null && dayCount in 1L..90L) {
                List(dayCount.toInt()) { offset ->
                    val day = start.plusDays(offset.toLong())
                    Measurement(day, totals[day.toString()] ?: 0.0)
                }
            } else totals.mapNotNull { (date, value) -> dateOrNull(date)?.let { Measurement(it, value) } }.sortedBy { it.date }
            val locale = if (data.prefs["language"] == "en") Locale.ENGLISH else Locale.KOREAN
            MeasurementChart(points, d.lime, data.unit, bars = true) { date ->
                if (dayCount != null && dayCount <= 7) date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                else date.statsDate()
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) { GoalSummary(db, compact = false, statsLayout = true) }
    }
}
