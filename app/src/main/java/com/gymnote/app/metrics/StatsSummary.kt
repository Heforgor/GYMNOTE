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
import com.gymnote.app.training.exerciseUsage
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.format.TextStyle
import java.util.Locale

private val d = StatsDesign

private enum class VolumeBucket(val title: Int) {
    Day(R.string.trend_daily_volume), Week(R.string.trend_weekly_volume),
    Month(R.string.trend_monthly_volume), Year(R.string.trend_yearly_volume);

    fun start(date: LocalDate, weekStart: DayOfWeek): LocalDate = when (this) {
        Day -> date
        Week -> date.with(TemporalAdjusters.previousOrSame(weekStart))
        Month -> date.withDayOfMonth(1)
        Year -> date.withDayOfYear(1)
    }

    fun next(date: LocalDate): LocalDate = when (this) {
        Day -> date.plusDays(1)
        Week -> date.plusWeeks(1)
        Month -> date.plusMonths(1)
        Year -> date.plusYears(1)
    }
}

private data class DetailVolumeTrend(val unit: VolumeBucket, val points: List<Measurement>)

private fun detailVolumeTrend(
    name: String, range: Dates, sessions: List<Workout>, rows: List<Lift>, data: DetailData, weekStart: DayOfWeek,
): DetailVolumeTrend {
    val dates = sessions.mapNotNull { dateOrNull(it.date) }
    val first = range.start ?: dates.minOrNull()
    val last = range.end ?: dates.maxOrNull()
    if (first == null || last == null) return DetailVolumeTrend(VolumeBucket.Month, emptyList())
    val days = ChronoUnit.DAYS.between(first, last) + 1
    val bucket = when (name) {
        "이번 주", "이번 달", "최근 7일", "최근 30일" -> VolumeBucket.Day
        "최근 90일" -> VolumeBucket.Week
        "6개월", "1년" -> VolumeBucket.Month
        "전체" -> if (days <= 730) VolumeBucket.Month else VolumeBucket.Year
        else -> when {
            days <= 31 -> VolumeBucket.Day
            days <= 90 -> VolumeBucket.Week
            days <= 730 -> VolumeBucket.Month
            else -> VolumeBucket.Year
        }
    }
    val totals = rows.groupBy { dateOrNull(it.workout.date)?.let { date -> bucket.start(date, weekStart) } }
        .mapValues { (_, values) -> data.mass(values.sumOf { it.volume }) }
    val counts = dates.groupingBy { bucket.start(it, weekStart) }.eachCount()
    val lastBucket = bucket.start(last, weekStart)
    val points = generateSequence(bucket.start(first, weekStart)) { current ->
        if (current < lastBucket) bucket.next(current) else null
    }.map { date ->
        val through = if (date == lastBucket) last else bucket.next(date).minusDays(1)
        Measurement(maxOf(first, date), totals[date] ?: 0.0, workouts = counts[date] ?: 0, through = through)
    }.toList()
    return DetailVolumeTrend(bucket, points)
}

internal data class DetailData(
    val records: List<Lift>, val sessions: List<Workout>, val gyms: List<Gym>, val prefs: Map<String, String>,
    val usage: Map<String, Pair<Int, Long>> = emptyMap(),
) {
    val place get() = prefs["statsPlace"].orEmpty()
    val unit get() = prefs["unit"].takeIf { it == "lb" } ?: "kg"
    val formula get() = prefs["formula"] ?: "Epley"
    fun mass(value: Double) = FitnessMath.display(value, unit)
}

@Composable
internal fun rememberDetailData(
    db: GymDatabase, includeUsage: Boolean = false, excludeWarmup: Boolean = false, committedRecords: Boolean = false,
): DetailData {
    val dao = db.dao()
    val gyms by remember(db) { dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    val prefs = settings(db)
    val place = prefs["statsPlace"].orEmpty()
    val warmup = !excludeWarmup && prefs["includeWarmup"] == "true"
    val drops = prefs["includeDrop"] != "false"
    if (committedRecords) {
        val rows = rememberCommittedRecordLifts(db, warmup, drops, place)
        return DetailData(rows, emptyList(), gyms, prefs)
    }
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val sessions = remember(workouts, place) {
        workouts.filter { it.status == "FINISHED" && it.deletedAt == null && (place.isEmpty() || it.gymId == place) }
    }
    val rows = remember(sessions, exercises, sets, warmup, drops) { lifts(sessions, exercises, sets, warmup, drops) }
    val usage = if (includeUsage) remember(workouts, exercises, sets) { exerciseUsage(workouts, exercises, sets) } else emptyMap()
    return DetailData(rows, sessions, gyms, prefs, usage)
}

@Composable
internal fun rememberCommittedRecordLifts(db: GymDatabase, warmup: Boolean, drop: Boolean, place: String = ""): List<Lift> {
    val snapshots by remember(db) { db.dao().observeFinishedWorkoutDetails() }.collectAsStateWithLifecycle(emptyList())
    return remember(snapshots, warmup, drop, place) { committedRecordLifts(snapshots, warmup, drop, place) }
}

internal fun detailNumber(number: Double): String = resultNumberFormat().formatResult(number)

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
                if (energyEnabled) StatTile(gymString(R.string.stats_estimated_calories), energy.takeIf { it.isNotEmpty() }?.sum()?.fmt() ?: "—",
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
            val periodName = data.prefs["statsPeriod"] ?: "이번 주"
            val sunday = data.prefs["weekStart"] == "Sunday"
            val trend = remember(period, periodName, sessions, rows, data.unit, sunday) {
                detailVolumeTrend(periodName, period, sessions, rows, data,
                    if (sunday) DayOfWeek.SUNDAY else DayOfWeek.MONDAY)
            }
            DetailHeading(gymString(trend.unit.title))
            val locale = if (data.prefs["language"] == "en") Locale.ENGLISH else Locale.KOREAN
            MeasurementChart(trend.points, d.lime, data.unit, bars = true) { date ->
                when (trend.unit) {
                    VolumeBucket.Day -> if (trend.points.size <= 7) date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                        else date.statsDate()
                    VolumeBucket.Week -> date.statsDate()
                    VolumeBucket.Month -> "${date.year}.${date.monthValue}"
                    VolumeBucket.Year -> date.year.toString()
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) { GoalSummary(db, compact = false, statsLayout = true) }
    }
}
