package com.gymnote.app.training

import androidx.room.withTransaction
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.FitnessMath

internal data class LiveRecord(val kind: String, val value: Double, val unit: String, val increase: Double)

internal class LiveRecords(private val db: GymDatabase) {
    suspend fun afterCompletion(exercise: WorkoutExercise, completedIds: Set<String>): LiveRecord? = db.withTransaction {
        val dao = db.dao()
        val active = dao.workout(exercise.workoutId) ?: return@withTransaction null
        if (active.status != "ACTIVE" || dao.setting("prNotice") == "false") return@withTransaction null
        val warmup = dao.setting("includeWarmup") == "true"
        val drop = dao.setting("includeDrop") != "false"
        val unit = dao.setting("unit") ?: "kg"
        val placeScoped = dao.setting("prByGym") != "false"
        val history = dao.completedMovementSets(exercise.exerciseId, exercise.weightMode, active.gymId, placeScoped)
            .map { it.set }
        val baseline = bannerRecordValues(history, warmup, drop)
        val current = dao.items(active.id).filter {
            it.exerciseId == exercise.exerciseId && it.weightMode == exercise.weightMode
        }.flatMap { dao.rows(it.id) }
        val session = bannerRecordValues(current.filterNot { it.id in completedIds }, warmup, drop)
        val scores = bannerRecordValues(current.filter { it.id in completedIds }, warmup, drop)
        fun storageKey(metric: String) = "_device:pr:${active.id}:${exercise.exerciseId}:${exercise.weightMode}:$metric"
        val seen = scores.keys.mapNotNull { metric ->
            dao.setting(storageKey(metric))?.toDoubleOrNull()?.let { metric to it }
        }.toMap()
        val notice = selectBannerRecord(scores, baseline, session, seen, unit)
        for ((metric, score) in scores) {
            val recorded = maxOf(score, session[metric] ?: score)
            if (seen[metric]?.let { recorded > it } != false) {
                dao.save(Setting(storageKey(metric), recorded.toString()))
            }
        }
        notice
    }
}

internal fun bannerRecordValues(sets: List<WorkoutSet>, warmup: Boolean, drop: Boolean): Map<String, Double> =
    buildMap {
        val valid = sets.filter {
            it.done && (it.reps ?: 0) > 0 && it.weightMg?.let { weight -> weight >= 0 } == true &&
                (warmup || it.type != "웜업") && (drop || it.type != "드랍")
        }
        valid.mapNotNull { it.weightMg }.maxOrNull()?.let { put("weight", it / 1_000_000.0) }
        valid.groupBy { it.weightMg }.forEach { (weight, rows) ->
            put("reps:$weight", rows.maxOf { requireNotNull(it.reps) }.toDouble())
        }
    }

internal fun selectBannerRecord(scores: Map<String, Double>, history: Map<String, Double>,
    session: Map<String, Double>, seen: Map<String, Double>, unit: String,
): LiveRecord? = scores.asSequence()
    .filter { (metric, _) -> metric == "weight" || metric.startsWith("reps:") }
    .sortedBy { (metric, _) -> if (metric == "weight") 0 else 1 }
    .mapNotNull { (metric, score) ->
        val prior = listOfNotNull(history[metric], session[metric], seen[metric]).maxOrNull()
        bannerIncrease(score, prior, seen[metric])?.let { LiveRecord(metric, score, unit, it) }
    }.firstOrNull()

internal fun bannerIncrease(score: Double, prior: Double?, already: Double?): Double? =
    if (prior != null && score > prior && (already == null || score > already)) score - prior else null

internal fun dailyRecord(past: Double, earlierToday: Double, active: Double, already: Double): Double? {
    val total = earlierToday + active
    return total.takeIf { past > 0.0 && active > 0.0 && it > maxOf(past, earlierToday, already) }
}

internal fun recordValues(sets: List<WorkoutSet>, warmup: Boolean, drop: Boolean, formula: String): Map<String, Double> {
    val measured = sets.filter { it.done && (warmup || it.type != "웜업") && (drop || it.type != "드랍") }
    if (measured.isEmpty()) return emptyMap()
    return buildMap {
        val load = measured.mapNotNull { it.weightMg?.div(1_000_000.0) }
        load.maxOrNull()?.let { put("weight", it) }
        measured.mapNotNull { row -> FitnessMath.oneRm(row.weightMg?.div(1_000_000.0) ?: 0.0, row.reps ?: 0, formula) }
            .maxOrNull()?.let { put("1rm", it) }
        measured.filter { it.weightMg != null }.groupBy { it.weightMg }.forEach { (weight, rows) ->
            rows.maxOfOrNull { it.reps ?: 0 }?.let { put("reps:$weight", it.toDouble()) }
        }
        put("volume", measured.sumOf { (it.weightMg?.div(1_000_000.0) ?: 0.0) * (it.reps ?: 0) })
    }
}
