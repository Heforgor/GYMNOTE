package com.gymnote.app.metrics

import com.gymnote.app.R
import com.gymnote.app.data.holdMillis
import com.gymnote.app.data.isTimedHold
import com.gymnote.app.training.MuscleLoad
import com.gymnote.app.training.workoutMuscleGroups
import com.gymnote.app.training.workoutMuscleLoads
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

internal enum class StatsMuscle(val label: Int, private vararg val regions: String) {
    Back(R.string.stats_back, "LATS", "RHOMBOIDS", "TRAPEZIUS"),
    Shoulder(R.string.stats_shoulder, "SHOULDERS_FRONT", "SHOULDERS_SIDE", "SHOULDERS_REAR"),
    Arms(R.string.stats_arms, "BICEPS", "TRICEPS", "FOREARMS"),
    Chest(R.string.stats_chest, "CHEST"),
    Legs(R.string.stats_legs, "GLUTES", "QUADS", "HAMSTRINGS", "ADDUCTORS", "ABDUCTORS", "CALVES", "SHINS"),
    Core(R.string.stats_core, "CORE", "OBLIQUES", "BACK_LOWER");

    fun matches(parts: Set<String>) = regions.any { it in parts }
}

internal enum class StatsMetric(val label: Int, val unit: Int, val legend: Int) {
    Volume(R.string.stats_volume_trend, R.string.stats_kg, R.string.stats_volume_legend),
    Sets(R.string.stats_set_trend, R.string.stats_sets_unit, R.string.stats_sets_legend),
    Reps(R.string.stats_reps_trend, R.string.stats_reps_unit, R.string.stats_reps_legend);

    fun value(lift: Lift): Double = when (this) {
        Volume -> lift.volume
        Sets -> 1.0
        Reps -> (lift.set.reps ?: 0).toDouble()
    }
}

internal data class StatsRecord(
    val lift: Lift, val date: LocalDate, val time: Instant?, val muscles: Set<StatsMuscle>,
) {
    val primaryMuscles: List<StatsMuscle> by lazy {
        val regions = workoutMuscleGroups(lift.movement.primaryMuscle)
        StatsMuscle.entries.filter { it.matches(regions) }
    }
}

internal fun prepareStatsRecords(rows: List<Lift>, zone: ZoneId, includeSecondary: Boolean,
    includeTimedHolds: Boolean = false,
): List<StatsRecord> =
    rows.mapNotNull { lift ->
        val set = lift.set
        val bodyweight = lift.movement.weightMode == "bodyweight"
        val timedHold = includeTimedHolds && lift.movement.isTimedHold && set.holdMillis()?.let { it > 0 } == true
        if (!timedHold && ((set.reps ?: 0) <= 0 || set.weightMg?.let { it < 0 } == true || (!bodyweight && set.weightMg == null))) {
            return@mapNotNull null
        }
        val workout = lift.workout
        val start = workout.startedAt?.let(Instant::ofEpochMilli)
        val date = start?.atZone(zone)?.toLocalDate() ?: dateOrNull(workout.date) ?: return@mapNotNull null
        val time = sequenceOf(set.completedAt, workout.endedAt, workout.startedAt).filterNotNull()
            .map(Instant::ofEpochMilli).firstOrNull { it.atZone(zone).toLocalDate() == date }
        val primary = workoutMuscleGroups(lift.movement.primaryMuscle)
        val secondary = if (includeSecondary) workoutMuscleGroups(lift.movement.secondaryMuscle) else emptySet()
        val parts = primary + secondary
        StatsRecord(lift, date, time, StatsMuscle.entries.filterTo(mutableSetOf()) { it.matches(parts) })
    }

internal val StatsRecord.availableAt: Instant
    get() = maxOf(time ?: Instant.MIN, lift.workout.endedAt?.let(Instant::ofEpochMilli) ?: Instant.MIN)

internal fun statsRecords(rows: List<Lift>, now: ZonedDateTime, includeSecondary: Boolean,
    includeTimedHolds: Boolean = false,
): List<StatsRecord> {
    val today = now.toLocalDate()
    val instant = now.toInstant()
    return prepareStatsRecords(rows, now.zone, includeSecondary, includeTimedHolds)
        .filter { it.date <= today && it.availableAt <= instant }
}

internal fun LocalDate.statsWeekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))

private fun LocalDate.periodStart(monthly: Boolean) = if (monthly) withDayOfMonth(1) else statsWeekStart()
private fun LocalDate.shiftPeriod(count: Long, monthly: Boolean) = if (monthly) plusMonths(count) else plusWeeks(count)

private fun StatsRecord.beforeOrAt(cutoff: ZonedDateTime): Boolean =
    date < cutoff.toLocalDate() || (date == cutoff.toLocalDate() && time?.isAfter(cutoff.toInstant()) != true)

internal data class MuscleSetTotals(val completed: Int, val byPart: List<Double>)

internal fun muscleSetTotals(records: List<StatsRecord>, now: ZonedDateTime, monthly: Boolean): MuscleSetTotals {
    val start = now.toLocalDate().periodStart(monthly)
    val seen = mutableSetOf<String>()
    val values = DoubleArray(StatsMuscle.entries.size)
    for (record in records) {
        val set = record.lift.set
        if (!set.done || set.type == "웜업" || record.date < start || !record.beforeOrAt(now) || !seen.add(set.id)) continue
        record.primaryMuscles.forEach { values[it.ordinal] += 1.0 }
    }
    return MuscleSetTotals(seen.size, values.toList())
}

internal data class MuscleVolumeComparison(val current: Double, val previous: Double) {
    val change get() = current - previous
    val weeklyBarTop get() = maxOf(current, previous)
}

internal fun comparisonVolumes(
    records: List<StatsRecord>, now: ZonedDateTime, monthly: Boolean, includeDrop: Boolean = true,
): List<MuscleVolumeComparison> {
    val current = now.toLocalDate().periodStart(monthly)
    val previous = current.shiftPeriod(-1, monthly)
    val previousRows = if (!monthly) {
        records.filter { it.date >= previous && it.date < current }
    } else {
        val dayOffset = ChronoUnit.DAYS.between(current, now.toLocalDate())
        val comparisonDay = previous.plusDays(dayOffset)
        if (comparisonDay >= current) records.filter { it.date >= previous && it.date < current }
        else records.filter { it.date >= previous && it.beforeOrAt(comparisonDay.atTime(now.toLocalTime()).atZone(now.zone)) }
    }
    val currentRows = records.filter { it.date >= current && it.beforeOrAt(now) }
    fun primaryVolumes(rows: List<StatsRecord>): DoubleArray {
        val volumes = DoubleArray(StatsMuscle.entries.size)
        for (record in rows) {
            val lift = record.lift
            val set = lift.set
            if (!set.done || set.type == "웜업" || (!includeDrop && set.type == "드랍")) continue
            if ((set.reps ?: 0) <= 0 || (set.weightMg ?: 0L) < 0) continue
            record.primaryMuscles.forEach { volumes[it.ordinal] += lift.volume }
        }
        return volumes
    }
    val currentVolumes = primaryVolumes(currentRows)
    val previousVolumes = primaryVolumes(previousRows)
    return StatsMuscle.entries.map { group ->
        MuscleVolumeComparison(currentVolumes[group.ordinal], previousVolumes[group.ordinal])
    }
}

// '전체'에서는 세트를 한 번만 집계한다. 부위별 통계는 한 세트가 사용한 각 근육군에 한 번씩 반영한다.
internal fun List<StatsRecord>.total(metric: StatsMetric, group: StatsMuscle?): Double =
    sumOf { if (group == null || group in it.muscles) metric.value(it.lift) else 0.0 }

internal data class WeeklyGrowth(
    val current: List<Double>, val previous: List<Double>, val previousAtSameTime: Double, val weekday: DayOfWeek,
    val currentRecordedDays: Set<Int>,
)

internal fun weeklyGrowth(records: List<StatsRecord>, now: ZonedDateTime, metric: StatsMetric, group: StatsMuscle?): WeeklyGrowth {
    val thisWeek = now.toLocalDate().statsWeekStart()
    val lastWeek = thisWeek.minusWeeks(1)
    val daily = records.filter { it.date >= lastWeek }.groupBy { it.date }
        .mapValues { (_, rows) -> rows.total(metric, group) }
    fun curve(start: LocalDate, count: Int): List<Double> =
        (0 until count).runningFold(0.0) { total, offset ->
            total + (daily[start.plusDays(offset.toLong())] ?: 0.0)
        }.drop(1)
    val lastCutoff = now.minusWeeks(1)
    val recordedDays = records.asSequence()
        .filter { it.date >= thisWeek && it.date <= now.toLocalDate() && (group == null || group in it.muscles) }
        .map { it.date.dayOfWeek.value % 7 }.toSet()
    return WeeklyGrowth(curve(thisWeek, now.dayOfWeek.value % 7 + 1), curve(lastWeek, 7),
        records.filter { it.date >= lastWeek && it.beforeOrAt(lastCutoff) }.total(metric, group), now.dayOfWeek, recordedDays)
}

internal data class StatsPeriod(val start: LocalDate, val value: Double) {
    // 일요일~토요일 중 더 많은 날이 속하는 달로 주차를 표시한다.
    val weekMonth: YearMonth get() = YearMonth.from(start.plusDays(3))
    val weekIndex: Int get() {
        val containing = weekMonth.atDay(1).statsWeekStart()
        val first = if (YearMonth.from(containing.plusDays(3)) == weekMonth) containing else containing.plusWeeks(1)
        return (ChronoUnit.WEEKS.between(first, start) + 1).toInt()
    }
}

internal fun periodTrend(
    records: List<StatsRecord>, today: LocalDate, count: Int, monthly: Boolean, metric: StatsMetric, group: StatsMuscle?,
): List<StatsPeriod> {
    val current = today.periodStart(monthly)
    val totals = records.groupBy { it.date.periodStart(monthly) }.mapValues { (_, rows) -> rows.total(metric, group) }
    return List(count) { index ->
        val start = current.shiftPeriod((index + 1 - count).toLong(), monthly)
        StatsPeriod(start, totals[start] ?: 0.0)
    }
}

internal data class FatigueSession(
    val title: String, val date: LocalDate, val end: Instant?, val loads: Map<String, MuscleLoad>,
)

internal fun fatigueSessions(records: List<StatsRecord>, includeSecondary: Boolean): List<FatigueSession> =
    records.groupBy { it.lift.workout.id }.values.map { entries ->
        val workout = entries.first().lift.workout
        val lifts = entries.map { it.lift }
        val items = lifts.distinctBy { it.movement.id }.map {
            if (includeSecondary) it.movement else it.movement.copy(secondaryMuscle = "")
        }
        FatigueSession(workout.title, entries.maxOf { it.date }, workout.endedAt?.let(Instant::ofEpochMilli),
            workoutMuscleLoads(items, lifts.groupBy({ it.movement.id }, { it.set })))
    }.sortedWith(compareBy<FatigueSession> { it.date }.thenBy { it.end ?: Instant.MAX })

internal fun fatigueAt(sessions: List<FatigueSession>, at: Instant, referenceHours: Int): Map<String, MuscleLoad> {
    val window = referenceHours * 3_600_000.0
    val totals = mutableMapOf<String, MuscleLoad>()
    for (session in sessions) {
        val end = session.end ?: continue
        if (end > at) continue
        val age = Duration.between(end, at).toMillis()
        val remaining = (1 - age / window).coerceIn(0.0, 1.0).toFloat()
        if (remaining == 0f) continue
        for ((region, load) in session.loads) {
            val accumulated = totals[region] ?: MuscleLoad()
            totals[region] = MuscleLoad(accumulated.primary + load.primary * remaining,
                accumulated.secondary + load.secondary * remaining)
        }
    }
    return totals
}
