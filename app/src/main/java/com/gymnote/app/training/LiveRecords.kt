package com.gymnote.app.training

import androidx.room.withTransaction
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.FitnessMath

internal class LiveRecords(private val db: GymDatabase) {
    suspend fun afterCompletion(exercise: WorkoutExercise): String? = db.withTransaction {
        val dao = db.dao()
        val active = dao.workout(exercise.workoutId) ?: return@withTransaction null
        if (active.status != "ACTIVE" || dao.setting("prNotice") == "false") return@withTransaction null
        val warmup = dao.setting("includeWarmup") == "true"
        val drop = dao.setting("includeDrop") != "false"
        val formula = dao.setting("formula") ?: "Epley"
        val unit = dao.setting("unit") ?: "kg"
        val placeScoped = dao.setting("prByGym") != "false"
        val history = dao.completedMovementSets(exercise.exerciseId, exercise.weightMode, active.gymId, placeScoped)
            .groupBy({ it.parentWorkoutId }, { it.set })
        val baseline = mutableMapOf<String, Double>()
        for (rows in history.values) {
            recordValues(rows, warmup, drop, formula).forEach { (metric, value) ->
                baseline[metric] = maxOf(baseline[metric] ?: 0.0, value)
            }
        }
        if (baseline.isEmpty()) return@withTransaction null
        val current = dao.items(active.id).filter {
            it.exerciseId == exercise.exerciseId && it.weightMode == exercise.weightMode
        }.flatMap { dao.rows(it.id) }
        val improved = mutableListOf<Pair<String, Double>>()
        recordValues(current, warmup, drop, formula).forEach { (metric, score) ->
            val key = "_device:pr:${active.id}:${exercise.exerciseId}:${exercise.weightMode}:$metric"
            val already = dao.setting(key)?.toDoubleOrNull() ?: 0.0
            val prior = baseline[metric] ?: 0.0
            if (score > maxOf(prior, already) && score > 0.0) {
                dao.save(Setting(key, score.toString()))
                improved.add(metric to score)
            }
        }
        val (metric, value) = improved.firstOrNull() ?: return@withTransaction null
        val description = when (metric) {
            "weight" -> "최대 중량"
            "1rm" -> "예상 1RM"
            "volume" -> "종목 볼륨"
            else -> "동일 중량 최대 반복"
        }
        val amount = if (metric.startsWith("reps:")) "${value.toInt()}회"
            else "${displayWeight((value * 1_000_000).toLong(), unit)} $unit"
        "${exercise.nameKo} $description 최고기록 · $amount"
    }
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
