package com.gymnote.app.training

import com.gymnote.app.data.WorkoutSet

internal data class SetProgressionTarget(val reps: IntRange? = null, val weightMg: Long? = null)

internal data class ProgressionPlan(
    val exerciseId: String,
    val enabled: Boolean = true,
    val reps: IntRange? = null,
    val stepMg: Long? = null,
    val count: Int? = null,
    val expected: Int = 0,
    val overrides: Map<String, SetProgressionTarget> = emptyMap(),
    val changedAfterCompletion: Boolean = false,
) {
    fun target(row: WorkoutSet, routine: Boolean): SetProgressionTarget {
        val custom = overrides[row.id]
        val fixed = row.plannedReps?.takeIf { routine && it > 0 }
        return SetProgressionTarget(
            custom?.reps ?: fixed?.let { it..it } ?: reps,
            custom?.weightMg ?: row.plannedWeightMg?.takeIf { routine && it > 0 },
        )
    }
}

internal fun WorkoutSet.isProgressionSet() = type == "일반"
private fun WorkoutSet.isValidProgressionSet() = done && (weightMg ?: 0) > 0 && (reps ?: 0) > 0

internal data class ProgressionSession(
    val rows: List<WorkoutSet>,
    val plan: ProgressionPlan?,
    val routine: Boolean = false,
    val compatible: Boolean = true,
) {
    val normal = rows.filter(WorkoutSet::isProgressionSet).sortedBy { it.position }
    val valid = normal.filter(WorkoutSet::isValidProgressionSet)
    val expected = maxOf(plan?.expected ?: 0, plan?.count ?: 0, normal.size)
    val volume = valid.sumOf { it.weightMg!! * it.reps!!.toDouble() }
    fun target(row: WorkoutSet) = plan?.target(row, routine) ?: SetProgressionTarget(
        row.plannedReps?.takeIf { routine && it > 0 }?.let { it..it },
        row.plannedWeightMg?.takeIf { routine && it > 0 },
    )
}

internal enum class ProgressionKind {
    AddWeight, AddRep, Maintain, Confirm, ReviewReduction, LargeStep, UnavailableWeight, Incomplete, Changed,
}

internal data class ProgressionSuggestion(
    val setId: String,
    val position: Int,
    val kind: ProgressionKind,
    val weightMg: Long?,
    val reps: Int?,
    val achieved: Int,
    val completed: Int,
    val expected: Int,
    val stepPercent: Double? = null,
    val volumeChange: Double? = null,
    val previousSetCount: Int? = null,
    val exertion: Double? = null,
)

internal fun applyProgressionInput(row: WorkoutSet, proposal: ProgressionSuggestion, unit: String): WorkoutSet {
    check(row.id == proposal.setId && !row.done && row.isProgressionSet())
    val weight = requireNotNull(proposal.weightMg)
    return row.copy(weightMg = weight, reps = requireNotNull(proposal.reps),
        originalUnit = unit, originalWeight = displayWeight(weight, unit))
}

internal fun progressionSuggestion(
    current: ProgressionSession,
    history: List<ProgressionSession>,
    canLoad: (Long) -> Boolean = { true },
): ProgressionSuggestion? {
    val plan = current.plan?.takeIf { it.enabled } ?: return null
    val nextIndex = current.normal.indexOfFirst { !it.done }
    if (nextIndex < 0) return null
    val next = current.normal[nextIndex]
    val range = current.target(next).reps ?: return null
    val latest = history.firstOrNull() ?: return null
    val older = history.getOrNull(1)
    if (latest.plan?.enabled == false || latest.valid.isEmpty()) return null
    val achieved = latest.normal.withIndex().count { (index, row) ->
        val target = latest.target(row).reps ?: current.normal.getOrNull(index)?.let(current::target)?.reps
        row.isValidProgressionSet() && target != null && row.reps!! >= target.last
    }
    val volumeChange = older?.volume?.takeIf { it > 0 }?.let { (latest.volume / it - 1) * 100 }
    fun result(kind: ProgressionKind, weight: Long? = null, reps: Int? = null, percent: Double? = null) =
        ProgressionSuggestion(next.id, next.position, kind, weight, reps, achieved, latest.valid.size, latest.expected,
            percent, volumeChange, older?.valid?.size, latest.normal.getOrNull(nextIndex)?.rpe)

    fun sameLayout(other: ProgressionSession): Boolean =
        other.compatible && current.expected == other.expected && current.normal.size == other.normal.size &&
            current.normal.zip(other.normal).all { (a, b) -> a.grip == b.grip }

    fun sameTargets(other: ProgressionSession): Boolean =
        other.plan?.enabled == true &&
            current.normal.zip(other.normal).all { (a, b) -> current.target(a) == other.target(b) }

    if (!sameLayout(latest)) return result(ProgressionKind.Changed)
    val prior = latest.normal[nextIndex].takeIf(WorkoutSet::isValidProgressionSet)
        ?: return result(ProgressionKind.Incomplete)
    val weight = prior.weightMg!!
    val reps = prior.reps!!
    if (plan.changedAfterCompletion || latest.plan?.changedAfterCompletion == true ||
        (latest.plan != null && !sameTargets(latest))) return result(ProgressionKind.Changed)

    val comparableOlder = older?.takeIf { sameLayout(it) && sameTargets(it) && it.valid.size == it.expected &&
        it.plan?.changedAfterCompletion != true &&
        latest.normal.zip(it.normal).all { (a, b) -> a.weightMg == b.weightMg } }
    // Only recorded goals can establish a streak. Earlier records still inform rep targets.
    val earnedIncrease = sameTargets(latest) && achieved == current.expected && comparableOlder != null &&
        comparableOlder.valid.all { row -> comparableOlder.target(row).reps?.let { row.reps!! >= it.last } == true }
    fun increasedWeight(before: Long): Long? {
        val step = plan.stepMg ?: return null
        return runCatching { Math.addExact(before, step) }.getOrNull()
    }
    if (current.normal.zip(latest.normal).any { (now, previous) ->
            val recorded = previous.weightMg?.takeIf { it > 0 } ?: return@any false
            val goalWeight = current.target(now).weightMg
            val entered = now.weightMg
            (goalWeight != null && goalWeight != recorded) ||
                (entered != null && entered != recorded && !(earnedIncrease && entered == increasedWeight(recorded)))
        }) return result(ProgressionKind.Changed)

    val completedCurrent = current.valid
    val currentBelowMinimum = completedCurrent.any { row ->
        current.target(row).reps?.let { row.reps!! < it.first } == true || (row.rpe ?: 0.0) >= 10.0
    }
    val currentIncomplete = current.normal.size != current.expected || current.normal.any { it.done && !it.isValidProgressionSet() }
    val latestComplete = latest.valid.size == latest.expected
    if (!latestComplete || currentIncomplete) {
        return result(ProgressionKind.Incomplete, weight, minOf(reps, range.last))
    }

    val repeatedMiss = latest.plan != null && comparableOlder != null &&
        reps < range.first && comparableOlder.normal[nextIndex].reps!! < range.first
    if (repeatedMiss) return result(ProgressionKind.ReviewReduction)
    if (currentBelowMinimum || reps < range.first || (prior.rpe ?: 0.0) >= 10.0) {
        return result(ProgressionKind.Maintain, weight, minOf(reps, range.last))
    }

    if (earnedIncrease) {
        val increment = plan.stepMg ?: return result(ProgressionKind.Maintain, weight, range.last)
        val percent = increment.toDouble() / weight * 100
        val candidate = increasedWeight(weight)
        return when {
            candidate == null || !canLoad(candidate) -> result(ProgressionKind.UnavailableWeight, weight, range.last, percent)
            // Optional exertion may defer an increase when the preceding work was maximal.
            latest.valid.any { (it.rpe ?: 0.0) >= 10.0 } -> result(ProgressionKind.Maintain, weight, range.last)
            percent > 10.0 -> result(ProgressionKind.LargeStep, candidate, range.first, percent)
            else -> result(ProgressionKind.AddWeight, candidate, range.first, percent)
        }
    }
    if (achieved == current.expected) return result(ProgressionKind.Confirm, weight, range.last)
    return when {
        reps < range.last -> result(ProgressionKind.AddRep, weight, reps + 1)
        else -> result(ProgressionKind.Maintain, weight, range.last)
    }
}
