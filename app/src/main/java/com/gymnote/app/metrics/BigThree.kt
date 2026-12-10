package com.gymnote.app.metrics

import java.time.LocalDate

internal enum class BigThreeSlot(val defaultId: String) {
    Bench("exercises-dataset:0025"),
    Squat("exercises-dataset:0043"),
    Deadlift("exercises-dataset:0032");

    val settingKey get() = "statsBigThree:$defaultId"
}

internal enum class BigThreeMetric { Maximum, EstimatedOneRm }

internal data class BigThreeTotals(
    val bestKg: List<Double?>,
    val historyKg: List<Pair<LocalDate, Double>>,
) {
    val totalKg: Double? get() = bestKg.filterNotNull().takeIf { it.size == BigThreeSlot.entries.size }?.sum()

    fun historySince(start: LocalDate?, today: LocalDate): List<Pair<LocalDate, Double>> {
        val carry = start?.let { from -> historyKg.lastOrNull { it.first < from } }
        val points = if (start == null) historyKg else historyKg.filter { it.first >= start }
        return buildList {
            if (start != null && carry != null && points.firstOrNull()?.first != start) add(start to carry.second)
            addAll(points)
            val last = lastOrNull()
            if (last != null && last.first < today) add(today to last.second)
        }
    }
}

internal fun bigThreeTotals(
    rows: List<Lift>, ids: List<String>, today: LocalDate, metric: BigThreeMetric, formula: String,
): BigThreeTotals {
    val slots = ids.withIndex().associate { (index, id) -> id to index }
    val best = arrayOfNulls<Double>(ids.size)
    if (ids.size != BigThreeSlot.entries.size || slots.size != ids.size) {
        return BigThreeTotals(best.toList(), emptyList())
    }
    val dailyBests = sortedMapOf<LocalDate, DoubleArray>()
    for (row in rows) {
        val index = slots[row.movement.exerciseId] ?: continue
        if (row.movement.weightMode != "external" || row.workout.status != "FINISHED" ||
            row.workout.deletedAt != null || !row.set.done || row.set.type == "웜업" ||
            (row.set.reps ?: 0) <= 0
        ) continue
        val date = dateOrNull(row.workout.date)?.takeIf { it <= today } ?: continue
        val value = when (metric) {
            BigThreeMetric.Maximum -> row.kg
            BigThreeMetric.EstimatedOneRm -> row.estimatedOneRm(formula)
        }?.takeIf { it.isFinite() && it > 0 } ?: continue
        val day = dailyBests.getOrPut(date) { DoubleArray(ids.size) }
        day[index] = maxOf(day[index], value)
    }
    val history = buildList {
        for ((date, day) in dailyBests) {
            var improved = false
            for (index in day.indices) {
                if (day[index] > (best[index] ?: 0.0)) {
                    best[index] = day[index]
                    improved = true
                }
            }
            if (improved && best.all { it != null }) add(date to best.filterNotNull().sum())
        }
    }
    return BigThreeTotals(best.toList(), history)
}
