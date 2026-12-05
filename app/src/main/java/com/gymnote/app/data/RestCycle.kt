package com.gymnote.app.data

data class SessionProgress(val nameKo: String, val nameEn: String, val completed: Int, val total: Int)

internal const val REST_BUDGET = "_restBudget"
internal const val REST_NOTICE_MARKER = "_lastRestNotice"

internal fun restBudget(workout: Workout, stored: String?): Long? =
    stored?.takeIf { it.substringBefore(':') == workout.id }
        ?.substringAfter(':')?.toLongOrNull()?.takeIf { it in 0L..600_000L }

internal fun restReady(workout: Workout, marker: String?) =
    workout.timerEndsAt == null && workout.timerRemainingMs == null && marker?.startsWith(workout.id + ":") == true
