package com.gymnote.app.metrics

import com.gymnote.app.ui.displayName
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.GymDesign
import com.gymnote.app.ui.optionLabel
import com.gymnote.app.R
import com.gymnote.app.data.*
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.SearchableExerciseSheet
import java.time.LocalDate

private val goalTypes = listOf("주간 운동 횟수", "운동 시간 (분)", "종목 중량", "체중 이하", "체지방률 이하", "골격근량 이상", "사용자 지정")

@Composable
fun GoalsScreen(db: GymDatabase) = MenuPage {
    MenuCard(icon = "goal") {
        Column(Modifier.fillMaxWidth().padding(GymDesign.menuInset),
            verticalArrangement = Arrangement.spacedBy(GymDesign.menuTitleGap)) {
            GoalSummary(db, compact = false)
        }
    }
}

@Composable
internal fun GoalSummary(db: GymDatabase, compact: Boolean, statsLayout: Boolean = false) {
    val dao = db.dao()
    val goals by remember(db) { dao.goals() }.collectAsStateWithLifecycle(emptyList())
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val items by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val bodies by remember(db) { dao.bodies() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.exercises() }.collectAsStateWithLifecycle(emptyList())
    val write = WriteAction()
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<Goal?>(null) }
    val options = com.gymnote.app.ui.LocalOptions.current
    val warmup = options["includeWarmup"] == "true"
    val drop = options["includeDrop"] != "false"
    val counts = remember(goals, workouts, items, sets, bodies, warmup, drop) {
        val inputs = GoalInputs(workouts, items, sets, bodies, warmup, drop)
        goals.associate { goal -> goal.id to progressFor(goal, inputs) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        if (statsLayout) DetailHeading(gymString(R.string.goals), Modifier.weight(1f))
        else Label(gymString(R.string.goals))
        if (!compact) TextButton(onClick = { editing = "new" }) {
            if (statsLayout) Text("+ " + gymString(R.string.add), color = StatsDesign.lime)
            else Text(gymString(R.string.add))
        }
    }
    if (goals.isEmpty()) {
        if (statsLayout) DetailCard(Modifier.fillMaxWidth()) {
            Text(gymString(R.string.goal_empty), Modifier.align(Alignment.CenterHorizontally),
                color = StatsDesign.muted, fontSize = StatsDesign.body, fontWeight = FontWeight.SemiBold)
            Button(onClick = { editing = "new" }, modifier = Modifier.align(Alignment.CenterHorizontally),
                colors = ButtonDefaults.buttonColors(containerColor = StatsDesign.lime, contentColor = androidx.compose.ui.graphics.Color.Black)) {
                Text(gymString(R.string.stats_goal_set), fontWeight = FontWeight.Bold)
            }
        } else Hint(gymString(R.string.goal_empty))
    }
    val visible = if (compact) goals.filter { it.achievedAt == null }.take(3) else goals
    visible.forEach { goal ->
        val (number, met) = counts[goal.id] ?: GoalProgress()
        val inverted = goal.isUpperLimit()
        val ratio = if (number == null) 0f else (if (inverted) goal.target / number.coerceAtLeast(.01) else number / goal.target)
            .toFloat().coerceIn(0f, 1f)
        val label = if (goal.metric == "사용자 지정") goal.displayName() else optionLabel(goal.metric)
        val actions: @Composable () -> Unit = {
            if (!compact) {
                if (goal.achievedAt != null) {
                    val day = java.time.Instant.ofEpochMilli(goal.achievedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                    Hint(gymString(R.string.first_achieved, day.toString()))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { editing = goal.id }) { Text(gymString(R.string.edit)) }
                    TextButton(onClick = { remove = goal }) { Text(gymString(R.string.delete)) }
                }
            }
        }
        if (statsLayout) DetailCard(Modifier.fillMaxWidth()) {
            Text(label, color = StatsDesign.text, fontSize = StatsDesign.body, fontWeight = FontWeight.Bold)
            Text(gymString(R.string.stats_goal_progress, number?.fmt() ?: "—", goal.target.fmt(),
                (ratio * 100).roundToInt()), color = StatsDesign.muted,
                fontSize = StatsDesign.axis, fontWeight = FontWeight.SemiBold)
            if (met) Text(gymString(R.string.goal_met), color = StatsDesign.lime, fontSize = StatsDesign.axis)
            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth(),
                color = StatsDesign.lime, trackColor = StatsDesign.detailNested)
            Hint("${goal.startDate} ~ ${goal.endDate}")
            actions()
        } else {
            LineItem(label, if (met) gymString(R.string.goal_met) else "${number?.fmt() ?: "—"} / ${goal.target.fmt()}")
            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
            Hint("${goal.startDate} ~ ${goal.endDate}")
            actions()
        }
    }
    editing?.let { id ->
        val existing = goals.find { it.id == id }
        val strength = remember(exercises) { exercises.filter { it.deletedAt == null && !it.isCardio } }
        GoalEditor(existing, strength, { editing = null }, { write { ExerciseDataset.install(context, db) } }) { row ->
            write { dao.save(row); editing = null }
        }
    }
    remove?.let { goal ->
        Confirm(gymString(R.string.delete_goal), gymString(R.string.confirm_goal_delete), { remove = null }, {
            write { dao.deleteGoal(goal.id); remove = null }
        }, gymString(R.string.delete))
    }
}

@Composable
private fun GoalEditor(existing: Goal?, exercises: List<Exercise>, close: () -> Unit,
    loadExercises: () -> Unit, save: (Goal) -> Unit) {
    val today = LocalDate.now()
    var metric by remember { mutableStateOf(existing?.metric ?: goalTypes.first()) }
    var first by remember { mutableStateOf(existing?.startDate ?: today.toString()) }
    var last by remember { mutableStateOf(existing?.endDate ?: today.plusDays(6).toString()) }
    var target by remember { mutableStateOf(existing?.target?.fmt().orEmpty()) }
    var source by remember { mutableStateOf(existing?.scope.orEmpty()) }
    var customValue by remember { mutableStateOf(existing?.scope?.substringAfterLast('|', "").orEmpty()) }
    var customTitle by remember { mutableStateOf(existing?.scope?.substringBeforeLast('|').orEmpty()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val startDate = dateOrNull(first)
    val endDate = dateOrNull(last)
    val n = target.positive()
    val valid = n != null && startDate != null && endDate != null && startDate <= endDate &&
        (metric != "종목 중량" || source.isNotBlank()) && (metric != "사용자 지정" || customTitle.trim().isNotBlank())
    AlertDialog(onDismissRequest = close, title = { Text(gymString(R.string.goals)) }, text = {
        Column {
            Selector(gymString(R.string.type), metric, goalTypes.map { it to optionLabel(it) }) { metric = it }
            if (metric == "종목 중량") {
                val selectedExercise = exercises.find { it.id == source }
                LineItem(gymString(R.string.movement), (selectedExercise?.displayName() ?: gymString(R.string.choose)) + " ▾") {
                    loadExercises()
                    picking = true
                }
            }
            if (metric == "사용자 지정") {
                Field(gymString(R.string.goal_name), customTitle, { customTitle = it })
                Field(gymString(R.string.current_value), customValue, { customValue = it }, true)
            }
            Field(gymString(R.string.target_value), target, { target = it }, true)
            Field(gymString(R.string.start_date), first, { first = it })
            Field(gymString(R.string.end_date), last, { last = it })
        }
    }, confirmButton = { TextButton(enabled = valid, onClick = {
        val scope = when (metric) {
            "종목 중량" -> source
            "사용자 지정" -> "${customTitle.trim().replace('|', ' ')}|${customValue.number() ?: ""}"
            else -> ""
        }
        val value = Goal(id = existing?.id ?: java.util.UUID.randomUUID().toString(), metric = metric,
            target = requireNotNull(n), startDate = first, endDate = last, scope = scope,
            achievedAt = existing?.achievedAt?.takeIf {
                existing.metric == metric && existing.target == n && existing.startDate == first && existing.endDate == last &&
                    (metric != "종목 중량" || existing.scope == scope)
            })
        save(value)
    }) { Text(gymString(R.string.save)) } }, dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } })
    if (picking) SearchableExerciseSheet(gymString(R.string.choose_movement), exercises, { picking = false }) { exercise ->
        source = exercise.id
        picking = false
    }
}
