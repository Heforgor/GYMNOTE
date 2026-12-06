package com.gymnote.app.training

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent

internal data class RestTimerDisplay(val remainingMs: Long, val budgetMs: Long, val running: Boolean) {
    val seconds: Int get() = restDisplaySeconds(remainingMs, running)
}

internal fun restDisplaySeconds(remainingMs: Long, running: Boolean): Int {
    val remaining = remainingMs.coerceAtLeast(0L)
    // Treat an exact second as the start of the new display interval.
    return (if (running) (remaining - 1).coerceAtLeast(0L) / 1_000
        else (remaining + 999) / 1_000).toInt()
}

internal fun restTimerDisplay(
    hasDeadline: Boolean, remainingMs: Long?, defaultMs: Long, budgetMs: Long, ready: Boolean,
): RestTimerDisplay {
    val remaining = remainingMs?.coerceAtLeast(0L) ?: defaultMs
    val running = hasDeadline && remaining > 0L
    val displayBudget = if (hasDeadline && !running || ready) remaining.coerceAtLeast(1L)
        else maxOf(budgetMs, remaining, 1L)
    return RestTimerDisplay(remaining, displayBudget, running)
}

internal data class RestClockSample(val wallMs: Long, val monotonicMs: Long) {
    companion object {
        fun now() = RestClockSample(System.currentTimeMillis(), SystemClock.elapsedRealtime())
    }
}

// Created only in debuggable builds. Do not log workout identifiers or recorded values.
internal class RestTimerTrace(private val clickedAtMs: Long) {
    private val recordedStages = mutableSetOf<String>()
    private var wallDeadline: Long? = null
    private var monotonicDeadline: Long? = null

    fun deadline(wallMs: Long?, monotonicMs: Long?) {
        wallDeadline = wallMs
        monotonicDeadline = monotonicMs
    }

    fun matches(wallMs: Long?, monotonicMs: Long?): Boolean =
        wallDeadline == wallMs && monotonicDeadline == monotonicMs

    fun mark(stage: String, atMs: Long = SystemClock.elapsedRealtime(), source: String? = null) {
        if (recordedStages.add(stage)) {
            val detail = source?.let { " source=$it" }.orEmpty()
            Log.d("RestTimer", "event=$clickedAtMs $stage +${atMs - clickedAtMs}ms$detail")
        }
    }
}

internal fun Modifier.traceRestDraw(trace: RestTimerTrace?, surface: String, source: String): Modifier =
    if (trace == null) this else drawWithContent {
        drawContent()
        // Records the draw pass for this content, not when the display presents it.
        trace.mark("${surface}_first_draw", source = source)
    }
