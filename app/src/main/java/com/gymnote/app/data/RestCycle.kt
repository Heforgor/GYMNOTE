package com.gymnote.app.data

data class SessionProgress(val nameKo: String, val nameEn: String, val completed: Int, val total: Int)

internal const val REST_BUDGET = "_restBudget"
internal const val REST_NOTICE_MARKER = "_lastRestNotice"

internal fun exerciseRestKey(exerciseId: String) = "exerciseRest:$exerciseId"

internal fun WorkoutExercise.configuredRestSeconds(stored: String?): Int? =
    if (stored == "default") null else stored?.toIntOrNull()?.takeIf { it in 0..600 } ?: restSeconds

internal fun adjustedRestDuration(remainingMs: Long?, fallbackMs: Long, deltaMs: Long): Long =
    ((remainingMs?.coerceAtLeast(0L) ?: fallbackMs) + deltaMs).coerceIn(0L, 600_000L)

internal fun restDurationSeconds(durationMs: Long): Int = ((durationMs + 999L) / 1_000L).toInt()

internal fun restBudget(workout: Workout, stored: String?): Long? =
    stored?.takeIf { it.substringBefore(':') == workout.id }
        ?.substringAfter(':')?.toLongOrNull()?.takeIf { it in 0L..600_000L }

internal data class SetRestDeadline(val wallMs: Long, val monotonicMs: Long, val durationMs: Long)

internal fun setRestDeadline(
    seconds: Int, eventWallMs: Long, eventMonotonicMs: Long, hasNextSet: Boolean, waitingForPartner: Boolean,
): SetRestDeadline? {
    if (seconds <= 0 || !hasNextSet || waitingForPartner) return null
    val duration = seconds * 1_000L
    return SetRestDeadline(eventWallMs + duration, eventMonotonicMs + duration, duration)
}

internal fun Workout.withSetRest(setId: String, rest: SetRestDeadline?): Workout = copy(
    timerSetId = setId.takeIf { rest != null }, timerEndsAt = rest?.wallMs,
    timerMonotonicMs = rest?.monotonicMs, timerRemainingMs = null,
)

internal fun Workout.hasSameRest(other: Workout): Boolean =
    timerSetId == other.timerSetId && timerEndsAt == other.timerEndsAt &&
        timerMonotonicMs == other.timerMonotonicMs && timerRemainingMs == other.timerRemainingMs

internal fun requireSetCompletion(item: WorkoutExercise, rows: List<WorkoutSet>, eventWallMs: Long) {
    if (item.isTimedHold) {
        require(rows.size == 1 && rows.single().startedAt?.let { it < eventWallMs } == true) {
            "플랭크 세트를 시작한 뒤 완료해 주세요."
        }
    } else require(rows.all { row -> (row.reps ?: 0) > 0 && (row.weightMg != null || item.weightMode == "bodyweight") }) {
        "중량과 1 이상의 횟수를 입력해 주세요."
    }
}

internal fun restReady(workout: Workout, marker: String?) =
    workout.timerEndsAt == null && workout.timerRemainingMs == null && marker?.startsWith(workout.id + ":") == true
