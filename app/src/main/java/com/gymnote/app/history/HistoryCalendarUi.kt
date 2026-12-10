package com.gymnote.app.history

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.StatsDesign
import com.gymnote.app.training.EntryMark
import com.gymnote.app.training.WorkoutDesign
import com.gymnote.app.training.workoutMuscleGroups
import com.gymnote.app.ui.gymString
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val d = WorkoutDesign
private val firstMonth = YearMonth.of(1900, 1)
private val lastMonth = YearMonth.of(2100, 12)

internal enum class HistoryMuscle(val label: Int, private vararg val regions: String) {
    Chest(R.string.history_muscle_chest, "CHEST"),
    Back(R.string.history_muscle_back, "LATS", "RHOMBOIDS", "TRAPEZIUS"),
    Shoulder(R.string.history_muscle_shoulder, "SHOULDERS_FRONT", "SHOULDERS_SIDE", "SHOULDERS_REAR"),
    Legs(R.string.history_muscle_legs, "GLUTES", "QUADS", "HAMSTRINGS", "ADDUCTORS", "ABDUCTORS", "CALVES", "SHINS"),
    Arms(R.string.history_muscle_arms, "BICEPS", "TRICEPS", "FOREARMS"),
    Core(R.string.history_muscle_core, "CORE", "OBLIQUES", "BACK_LOWER");

    val color get() = d.historyMuscleColors[ordinal]
    fun includes(groups: Set<String>) = regions.any { it in groups }
}

internal data class HistoryDay(
    val workouts: Int = 0,
    val bodies: Int = 0,
    val muscles: Set<HistoryMuscle> = emptySet(),
)

internal fun BodyRecord.hasMeasurements() =
    weightKg != null || fatPercent != null || muscleKg != null || heightCm != null || bmr != null

internal fun historyDayMarks(
    workouts: List<Workout>, exercises: List<WorkoutExercise>, sets: List<WorkoutSet>,
    bodies: List<BodyRecord>, includeMuscles: Boolean,
): Map<String, HistoryDay> {
    val result = mutableMapOf<String, HistoryDay>()
    val dates = mutableMapOf<String, String>()
    for (workout in workouts) {
        if (workout.status != "FINISHED" || workout.deletedAt != null) continue
        dates[workout.id] = workout.date
        val entry = result[workout.date] ?: HistoryDay()
        result[workout.date] = entry.copy(workouts = entry.workouts + 1)
    }
    for (body in bodies) {
        if (body.deletedAt != null || !body.hasMeasurements()) continue
        val entry = result[body.date] ?: HistoryDay()
        result[body.date] = entry.copy(bodies = entry.bodies + 1)
    }
    if (includeMuscles) {
        val completedExercises = sets.asSequence().filter { it.done }.map { it.instanceId }.toSet()
        for (exercise in exercises) {
            val date = dates[exercise.workoutId] ?: continue
            if (exercise.id !in completedExercises) continue
            val groups = workoutMuscleGroups(exercise.primaryMuscle) + workoutMuscleGroups(exercise.secondaryMuscle)
            val entry = result.getValue(date)
            result[date] = entry.copy(muscles = entry.muscles + HistoryMuscle.entries.filter { it.includes(groups) })
        }
    }
    return result
}

@Composable
internal fun HistoryMainHeader(tab: Int, onTab: (Int) -> Unit, compare: () -> Unit, add: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = d.historyHeaderHeight).padding(horizontal = d.inset),
        verticalAlignment = Alignment.CenterVertically) {
        Text(gymString(R.string.history), Modifier.weight(1f), color = d.text, fontSize = d.historyTitle,
            fontWeight = FontWeight.Bold)
        if (tab == 1) HistoryIconButton("photoCompare", gymString(R.string.body_compare_title), d.accent, compare)
        HistoryIconButton("squareAdd", gymString(R.string.add), if (tab == 1) StatsDesign.bodyYellow else d.accent, add)
    }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        listOf(R.string.history_workout_tab, R.string.body).forEachIndexed { index, label ->
            val selected = index == tab
            val accent = if (index == 1) StatsDesign.bodyYellow else d.accent
            val textColor = animateColorAsState(if (selected) accent else d.text, tween(GymMotion.tab), label = "History tab").value
            Box(Modifier.weight(1f).heightIn(min = d.historyTabHeight)
                .clip(RoundedCornerShape(topStart = d.historyCalendarInset, topEnd = d.historyCalendarInset))
                .background(if (selected && index == 0) d.historyTabSelected else Color.Transparent)
                .selectable(selected, role = Role.Tab) { onTab(index) }) {
                Text(gymString(label), Modifier.align(Alignment.Center),
                    color = textColor, fontSize = d.historyTabText, fontWeight = FontWeight.Bold)
                if (selected) Box(Modifier.align(Alignment.BottomCenter)
                    .size(d.historyTabMarkerWidth, d.historyTabMarkerHeight).background(accent, CircleShape))
            }
        }
    }
    HorizontalDivider(color = d.completionBorder)
}

@Composable
internal fun HistoryCalendar(
    month: YearMonth, marks: Map<String, HistoryDay>, selected: String?, showMuscles: Boolean,
    onMonth: (YearMonth) -> Unit, onDay: (String) -> Unit, toggle: () -> Unit,
) {
    val context = LocalContext.current
    val prevMonth = gymString(R.string.history_previous_month)
    val nextMonth = gymString(R.string.history_next_month)
    val monthLabel = gymString(R.string.history_month_label, month.year, month.monthValue)
    val weekdays = gymString(R.string.history_weekdays).split('|')
    fun move(amount: Long): Boolean {
        val target = month.plusMonths(amount)
        if (target !in firstMonth..lastMonth) return false
        onMonth(target)
        return true
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = d.historyInset, vertical = d.historyInset)
        .clip(RoundedCornerShape(d.historyCalendarCorner)).background(d.historyCalendarBackground)
        .pointerInput(month, onMonth) {
            var drag = 0f
            detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
                if (abs(drag) >= d.touchSize.toPx()) move(if (drag > 0) -1 else 1)
            }) { _, delta -> drag += delta }
        }.padding(horizontal = d.historyCalendarInset, vertical = d.historyInset)) {
        Row(Modifier.fillMaxWidth().padding(start = d.historyCalendarInset),
            verticalAlignment = Alignment.CenterVertically) {
            Text(monthLabel, Modifier.weight(1f).clickable {
                DatePickerDialog(context, { _, y, m, _ -> onMonth(YearMonth.of(y, m + 1)) },
                    month.year, month.monthValue - 1, 1).apply {
                    val zone = ZoneId.systemDefault()
                    datePicker.minDate = firstMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    datePicker.maxDate = lastMonth.atEndOfMonth().atStartOfDay(zone).toInstant().toEpochMilli()
                }.show()
            }.semantics {
                customActions = listOf(CustomAccessibilityAction(prevMonth) { move(-1) },
                    CustomAccessibilityAction(nextMonth) { move(1) })
            }, color = d.text, fontSize = d.historyCalendarTitle, fontWeight = FontWeight.Bold, maxLines = 2)
            HistoryIconButton("back", prevMonth, d.muted, { move(-1) }, d.historyMonthArrow)
            Text(gymString(if (showMuscles) R.string.history_muscle_mode else R.string.history_count_mode),
                Modifier.clickable(role = Role.Button, onClick = toggle).padding(vertical = d.historyCalendarInset),
                color = d.text, fontWeight = FontWeight.Bold, fontSize = d.historyCalendarControl)
            HistoryIconButton("next", nextMonth, d.muted, { move(1) }, d.historyMonthArrow)
        }
        Row {
            weekdays.forEachIndexed { index, label ->
                Box(Modifier.weight(1f).height(d.historyWeekdayHeight), contentAlignment = Alignment.Center) {
                    Text(label, color = weekdayColor(index, d.text), fontSize = d.historyDayText, fontWeight = FontWeight.Bold)
                }
            }
        }
        AnimatedContent(month, label = "Calendar month", transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            slideInHorizontally(tween(250)) { it * direction } togetherWith
                slideOutHorizontally(tween(250)) { -it * direction }
        }) { displayedMonth ->
            val first = displayedMonth.atDay(1)
            val offset = first.dayOfWeek.value % 7
            val rowCount = (offset + displayedMonth.lengthOfMonth() + 6) / 7
            Column(Modifier.fillMaxWidth()) {
                repeat(rowCount) { week ->
                    Row {
                        repeat(7) { index ->
                            val date = first.plusDays((week * 7 + index - offset).toLong())
                            val iso = date.toString()
                            HistoryCalendarDay(date, date.month == displayedMonth.month, marks[iso] ?: HistoryDay(), selected == iso,
                                showMuscles, index, Modifier.weight(1f)) {
                                if (YearMonth.from(date) in firstMonth..lastMonth) onDay(iso)
                            }
                        }
                    }
                }
            }
        }
        val legend = if (showMuscles) HistoryMuscle.entries.map { it.label to it.color } else listOf(
            R.string.history_workout_legend to d.accent,
            R.string.history_body_legend to d.historyBody,
        )
        HistoryLegend(legend)
    }
}

private fun weekdayColor(dayIndex: Int, default: Color) = when (dayIndex) {
    0 -> d.accent
    6 -> d.historySaturday
    else -> default
}

@Composable
private fun HistoryCalendarDay(
    date: LocalDate, inMonth: Boolean, mark: HistoryDay, isSelected: Boolean, muscleMode: Boolean,
    dayIndex: Int, modifier: Modifier, click: () -> Unit,
) {
    val title = gymString(R.string.history_records_day_summary, date.toString(), mark.workouts, mark.bodies)
    val groups = if (muscleMode) mark.muscles.sortedBy { it.ordinal } else emptyList()
    val names = groups.map { gymString(it.label) }.joinToString()
    val color = if (groups.isNotEmpty()) d.text else weekdayColor(dayIndex, if (mark.workouts > 0) d.text else d.muted)
    Box(modifier.height(d.historyDayHeight).selectable(isSelected, role = Role.Button, onClick = click)
        .semantics { contentDescription = if (names.isEmpty()) title else "$title, $names" },
        contentAlignment = Alignment.Center) {
        Box(Modifier.offset(y = -d.historyDot / 2).size(d.historyMuscleDisk)
            .then(if (isSelected) Modifier.border(1.dp, d.accent, CircleShape) else Modifier),
            contentAlignment = Alignment.Center) {
            if (groups.isNotEmpty()) {
                Canvas(Modifier.fillMaxSize().padding(if (isSelected) 2.dp else 0.dp)) {
                    val sweep = 360f / groups.size
                    groups.forEachIndexed { index, group ->
                        drawArc(group.color.copy(alpha = if (inMonth) 1f else .42f), -90f + sweep * index,
                            sweep, useCenter = true)
                    }
                }
            }
            Text(date.dayOfMonth.toString(), color = color.copy(alpha = if (inMonth || isSelected) 1f else .42f),
                fontSize = d.historyDayText, fontWeight = FontWeight.SemiBold)
        }
        if (!muscleMode) {
            val count = mark.workouts + mark.bodies
            if (count > 0) Canvas(Modifier.align(Alignment.BottomCenter).padding(bottom = d.historyDot / 2)
                .fillMaxWidth(.74f).height(d.historyDot)) {
                val spacing = minOf(size.width / count, size.height * 1.22f)
                val radius = minOf(spacing * .43f, size.height / 2)
                for (index in 0 until count) {
                    val ink = when {
                        index < mark.workouts -> d.accent
                        else -> d.historyBody
                    }
                    drawCircle(ink, radius, Offset(center.x + (index - (count - 1) / 2f) * spacing, center.y))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryLegend(legend: List<Pair<Int, Color>>) {
    FlowRow(Modifier.fillMaxWidth().padding(vertical = d.historyCalendarInset),
        horizontalArrangement = Arrangement.spacedBy(d.historyLegendGap, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(d.historyLegendGap)) {
        legend.forEach { (label, color) ->
            Row(horizontalArrangement = Arrangement.spacedBy(d.historyDot), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(d.historyDot).background(color, CircleShape))
                Text(gymString(label), color = d.muted, fontSize = d.historyLegendText, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun HistoryWorkoutRow(workout: Workout, options: HistoryOptions, open: () -> Unit, more: () -> Unit) {
    val zone = ZoneId.of(workout.zoneId)
    val clockFormat = if (options.clock24) timeDisplay else DateTimeFormatter.ofPattern("a h:mm", java.util.Locale.KOREAN)
    fun format(time: Long) = Instant.ofEpochMilli(time).atZone(zone).format(clockFormat)
    val period = workout.startedAt?.let { start ->
        val end = workout.endedAt
        if (end == null) format(start) else "${format(start)}~${format(end)}"
    } ?: "—"
    val duration = gymString(R.string.history_minutes, workout.elapsedMs / 60_000L)
    Row(Modifier.fillMaxWidth().heightIn(min = d.historyRowHeight).padding(horizontal = d.historyInset),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = d.historyRowHeight).clickable(role = Role.Button, onClick = open)
            .padding(start = d.historyCalendarInset), horizontalArrangement = Arrangement.spacedBy(d.inset),
            verticalAlignment = Alignment.CenterVertically) {
            HistoryGlyph("rating", d.muted, Modifier.size(d.historyRatingIcon))
            Column(Modifier.weight(1f).padding(vertical = d.historyDot)) {
                Text(workout.title, color = d.text, fontSize = d.historyRowTitle, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${workout.date}  $period, $duration", color = d.muted, fontSize = d.historyRowMeta,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        HistoryIconButton("more", gymString(R.string.more), d.muted, more)
    }
}

@Composable
internal fun HistoryEmpty(label: String) {
    Text(label, Modifier.fillMaxWidth().padding(d.inset), color = d.muted, textAlign = TextAlign.Center)
}

@Composable
internal fun HistoryIconButton(mark: String, label: String, color: Color, click: () -> Unit,
    width: androidx.compose.ui.unit.Dp = d.touchSize) {
    Box(Modifier.width(width).height(d.touchSize).clickable(role = Role.Button, onClick = click)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        HistoryGlyph(mark, color, Modifier.size(d.historyIcon))
    }
}

@Composable
private fun HistoryGlyph(mark: String, color: Color, modifier: Modifier) {
    if (mark !in setOf("rating", "squareAdd", "photoCompare")) {
        EntryMark(mark, color, modifier)
        return
    }
    Canvas(modifier) {
        val stroke = size.minDimension * .085f
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        if (mark == "photoCompare") {
            drawRoundRect(color, point(.10f, .17f), Size(size.width * .8f, size.height * .66f),
                CornerRadius(stroke), style = Stroke(stroke))
            drawLine(color, point(.50f, .17f), point(.50f, .83f), stroke)
            drawLine(color, point(.17f, .66f), point(.30f, .49f), stroke, StrokeCap.Round)
            drawLine(color, point(.30f, .49f), point(.44f, .66f), stroke, StrokeCap.Round)
            drawCircle(color, stroke, point(.69f, .40f))
        } else if (mark == "squareAdd") {
            drawRoundRect(color, point(.10f, .10f), Size(size.width * .8f, size.height * .8f), CornerRadius(stroke * 1.7f),
                style = Stroke(stroke))
            drawLine(color, point(.33f, .50f), point(.67f, .50f), stroke, StrokeCap.Round)
            drawLine(color, point(.50f, .33f), point(.50f, .67f), stroke, StrokeCap.Round)
        } else {
            drawRoundRect(color, point(.05f, .44f), Size(size.width * .20f, size.height * .44f), CornerRadius(stroke * .55f))
            drawPath(Path().apply {
                moveTo(size.width * .32f, size.height * .47f)
                quadraticTo(size.width * .46f, size.height * .36f, size.width * .51f, size.height * .22f)
                cubicTo(size.width * .56f, size.height * .09f, size.width * .75f, size.height * .15f, size.width * .68f, size.height * .31f)
                lineTo(size.width * .62f, size.height * .42f)
                lineTo(size.width * .85f, size.height * .42f)
                quadraticTo(size.width, size.height * .42f, size.width * .91f, size.height * .57f)
                lineTo(size.width * .81f, size.height * .78f)
                quadraticTo(size.width * .78f, size.height * .85f, size.width * .69f, size.height * .85f)
                lineTo(size.width * .51f, size.height * .85f)
                quadraticTo(size.width * .43f, size.height * .85f, size.width * .33f, size.height * .77f)
            }, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
