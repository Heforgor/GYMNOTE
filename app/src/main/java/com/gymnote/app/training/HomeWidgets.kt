package com.gymnote.app.training

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.metrics.FitnessMath
import com.gymnote.app.metrics.GoalInputs
import com.gymnote.app.metrics.LineItem
import com.gymnote.app.metrics.accomplishments
import com.gymnote.app.metrics.fmt
import com.gymnote.app.metrics.lifts
import com.gymnote.app.metrics.progressFor
import java.time.LocalDate

@Composable
internal fun WeeklyGoal(db: GymDatabase, history: List<Workout>, today: LocalDate) {
    val goals by remember(db) { db.dao().goals() }.collectAsStateWithLifecycle(emptyList())
    val date = today.toString()
    val goal = goals.firstOrNull { it.metric == "주간 운동 횟수" && date in it.startDate..it.endDate } ?: return
    val (amount, achieved) = remember(goal, history, today) { progressFor(goal, GoalInputs(workouts = history), today) }
    if (amount == null) return
    val status = if (achieved) " · 달성" else ""
    Text("운동 목표  ${amount.fmt()}/${goal.target.fmt()}회$status", style = MaterialTheme.typography.bodySmall)
    LinearProgressIndicator(
        progress = { (amount / goal.target).toFloat().coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 3.dp)
    )
}

@Composable
internal fun HomeBody(db: GymDatabase, today: LocalDate, unit: String) {
    val body by remember(db, today) { db.dao().latestBody(today.toString()) }.collectAsStateWithLifecycle(null)
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text("신체 요약", style = MaterialTheme.typography.titleMedium)
        val row = body
        if (row == null) {
            Text("저장된 신체 기록이 없습니다", style = MaterialTheme.typography.bodySmall)
        } else {
            fun mass(kg: Double?) = kg?.let { "${FitnessMath.display(it, unit).fmt()} $unit" } ?: "—"
            LineItem("체중", mass(row.weightKg))
            LineItem("체지방률", row.fatPercent?.let { "${it.fmt()}%" } ?: "—")
            LineItem("골격근량", mass(row.muscleKg))
            Text(row.date, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun HomeRecords(
    history: List<Workout>, exercises: List<WorkoutExercise>, sets: List<WorkoutSet>,
    today: LocalDate, options: Map<String, String>
) {
    val warmup = options["includeWarmup"] == "true"
    val drop = options["includeDrop"] != "false"
    val formula = options["formula"] ?: "Epley"
    val unit = options["unit"] ?: "kg"
    val records = remember(history, exercises, sets, today, warmup, drop, formula) {
        val finished = history.filter { it.date <= today.toString() }
        accomplishments(lifts(finished, exercises, sets, warmup, drop), formula)
            .asSequence().filter { it.metric == "최대 중량" }.take(3).toList()
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text("최고기록", style = MaterialTheme.typography.titleMedium)
        if (records.isEmpty()) Text("갱신한 최고기록이 없습니다", style = MaterialTheme.typography.bodySmall)
        records.forEach { record -> LineItem(record.name, "${FitnessMath.display(record.value, unit).fmt()} $unit") }
    }
}
