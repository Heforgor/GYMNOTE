package com.gymnote.app.metrics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.gymnote.app.R
import com.gymnote.app.training.muscles
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal const val SHOW_MUSCLE_RECOVERY = "showMuscleRecovery"
internal const val RECOVERY_REFERENCE_HOURS = "recoveryReferenceHours"
internal val recoveryHourChoices = listOf(12, 24, 36, 48, 72, 96, 120, 168)

internal fun recoveryReferenceHours(value: String?): Int = value?.toIntOrNull()?.takeIf { it in recoveryHourChoices } ?: 48

internal data class MuscleUse(val muscle: String, val date: LocalDate, val endedAt: Instant?)

internal fun latestMuscleUses(
    lifts: List<Lift>, includeSecondary: Boolean, now: Instant, today: LocalDate
): List<MuscleUse> {
    // A date-only workout might have been later than a timed workout on that day.
    val byRecency = compareBy<MuscleUse> { it.date }.thenBy { it.endedAt ?: Instant.MAX }
    val latest = mutableMapOf<String, MuscleUse>()
    for (session in lifts.groupBy { it.workout.id }.values) {
        val workout = session.first().workout
        val date = dateOrNull(workout.date) ?: continue
        val end = workout.endedAt?.let(Instant::ofEpochMilli)
        if (date > today || end?.isAfter(now) == true) continue

        val names = session.asSequence().map { it.movement }.distinctBy { it.id }.flatMap { movement ->
            val primary = muscles(movement.primaryMuscle)
            (if (includeSecondary) primary + muscles(movement.secondaryMuscle) else primary).asSequence()
        }.toSet()
        for (name in names) {
            val use = MuscleUse(name, date, end)
            val previous = latest[name]
            if (previous == null || byRecency.compare(use, previous) > 0) latest[name] = use
        }
    }
    return latest.values.sortedWith(byRecency.reversed().thenBy { it.muscle })
}

internal data class RecoveryTiming(val elapsedMinutes: Long, val remainingMinutes: Long)

internal fun MuscleUse.timing(at: Instant, referenceHours: Int): RecoveryTiming? {
    val end = endedAt ?: return null
    if (at.isBefore(end)) return null
    val elapsed = Duration.between(end, at).toMinutes()
    return RecoveryTiming(elapsed, (referenceHours * 60L - elapsed).coerceAtLeast(0))
}

@Composable
internal fun MuscleRecoveryPanel(
    records: List<Lift>, options: Map<String, String>, compact: Boolean = false, modifier: Modifier = Modifier
) {
    val hours = recoveryReferenceHours(options[RECOVERY_REFERENCE_HOURS])
    val includeSecondary = options["includeSecondary"] != "false"
    val zone = ZoneId.systemDefault()
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            clock = System.currentTimeMillis()
            delay(60_000L - Math.floorMod(clock, 60_000L))
        }
    }
    val now = Instant.ofEpochMilli(clock)
    val today = now.atZone(zone).toLocalDate()
    val latest = remember(records, includeSecondary, now, today) { latestMuscleUses(records, includeSecondary, now, today) }
    var ahead by rememberSaveable(hours) { mutableIntStateOf(0) }

    Column(modifier.fillMaxWidth()) {
        Text(gymString(R.string.muscle_recovery), style = MaterialTheme.typography.titleMedium)
        if (latest.isEmpty()) {
            Hint(gymString(R.string.no_muscle_data))
            return@Column
        }
        Hint(gymString(R.string.recovery_reference_display, hours))
        if (!compact && latest.any { it.endedAt != null }) {
            val description = gymString(R.string.recovery_preview)
            Text(if (ahead == 0) gymString(R.string.recovery_now) else gymString(R.string.recovery_ahead, ahead),
                style = MaterialTheme.typography.bodySmall)
            Slider(
                value = ahead.toFloat(),
                onValueChange = { ahead = it.roundToInt() },
                valueRange = 0f..hours.toFloat(),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = description }
            )
        }
        val at = if (compact) now else now.plus(Duration.ofHours(ahead.toLong()))
        val displayed = if (compact) latest.take(3) else latest
        displayed.forEach { use ->
            val timing = use.timing(at, hours)
            val remaining = when {
                timing == null -> "—"
                timing.remainingMinutes == 0L -> gymString(R.string.recovery_reference_elapsed)
                else -> gymString(R.string.recovery_time_left, recoveryDuration(timing.remainingMinutes))
            }
            LineItem(optionLabel(use.muscle), remaining)
            val elapsedLabel = if (timing == null) gymString(R.string.recovery_missing_time, use.date.toString())
                else gymString(R.string.recovery_time_since, recoveryDuration(timing.elapsedMinutes))
            Hint(elapsedLabel)
        }
        if (!compact) Hint(gymString(R.string.recovery_explanation))
    }
}

@Composable
private fun recoveryDuration(minutes: Long): String = when {
    minutes >= 24 * 60 -> gymString(R.string.recovery_days_hours, minutes / (24 * 60), minutes / 60 % 24)
    minutes >= 60 -> gymString(R.string.recovery_hours_minutes, minutes / 60, minutes % 60)
    else -> gymString(R.string.minute_count, minutes)
}
