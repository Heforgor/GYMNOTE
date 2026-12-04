package com.gymnote.app.metrics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.data.*
import com.gymnote.app.training.Confirm
import java.time.LocalDate

private val goalTypes = listOf("주간 운동 횟수", "운동 시간 (분)", "종목 중량", "체중 이하", "체지방률 이하", "골격근량 이상", "사용자 지정")

@Composable
fun GoalsScreen(db: GymDatabase) = Page { GoalSummary(db, compact = false) }

@Composable
internal fun GoalSummary(db: GymDatabase, compact: Boolean) {
    val dao = db.dao()
    val goals by remember(db) { dao.goals() }.collectAsStateWithLifecycle(emptyList())
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val items by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val bodies by remember(db) { dao.bodies() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.exercises() }.collectAsStateWithLifecycle(emptyList())
    val write = WriteAction()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf<Goal?>(null) }
    val options = com.gymnote.app.ui.LocalOptions.current
    val warmup = options["includeWarmup"] == "true"
    val drop = options["includeDrop"] != "false"
    val counts = remember(goals, workouts, items, sets, bodies, warmup, drop) {
        val inputs = GoalInputs(workouts, items, sets, bodies, warmup, drop)
        goals.associate { goal -> goal.id to progressFor(goal, inputs) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Label("목표")
        if (!compact) TextButton(onClick = { editing = "new" }) { Text("＋ 추가") }
    }
    if (goals.isEmpty()) Hint("저장된 목표가 없습니다.")
    val visible = if (compact) goals.filter { it.achievedAt == null }.take(3) else goals
    visible.forEach { goal ->
        val (number, met) = counts[goal.id] ?: GoalProgress()
        val inverted = goal.isUpperLimit()
        val ratio = if (number == null) 0f else (if (inverted) goal.target / number.coerceAtLeast(.01) else number / goal.target)
            .toFloat().coerceIn(0f, 1f)
        val label = goal.displayName()
        LineItem(label, if (met) "달성" else "${number?.fmt() ?: "—"} / ${goal.target.fmt()}")
        LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
        Hint("${goal.startDate} ~ ${goal.endDate}")
        if (!compact) {
            if (goal.achievedAt != null) {
                val day = java.time.Instant.ofEpochMilli(goal.achievedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                Hint("최초 달성 $day")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { editing = goal.id }) { Text("편집") }
                TextButton(onClick = { remove = goal }) { Text("삭제") }
            }
        }
    }
    editing?.let { id ->
        val existing = goals.find { it.id == id }
        GoalEditor(existing, exercises.filter { it.deletedAt == null }, { editing = null }) { row ->
            write { dao.save(row); editing = null }
        }
    }
    remove?.let { goal ->
        Confirm("목표 삭제", "목표를 삭제하시겠습니까?", { remove = null }, {
            write { dao.deleteGoal(goal.id); remove = null }
        }, "삭제")
    }
}

@Composable
private fun GoalEditor(existing: Goal?, exercises: List<Exercise>, close: () -> Unit, save: (Goal) -> Unit) {
    val today = LocalDate.now()
    var metric by remember { mutableStateOf(existing?.metric ?: goalTypes.first()) }
    var first by remember { mutableStateOf(existing?.startDate ?: today.toString()) }
    var last by remember { mutableStateOf(existing?.endDate ?: today.plusDays(6).toString()) }
    var target by remember { mutableStateOf(existing?.target?.fmt().orEmpty()) }
    var source by remember { mutableStateOf(existing?.scope.orEmpty()) }
    var customValue by remember { mutableStateOf(existing?.scope?.substringAfterLast('|', "").orEmpty()) }
    var customTitle by remember { mutableStateOf(existing?.scope?.substringBeforeLast('|').orEmpty()) }
    val startDate = dateOrNull(first)
    val endDate = dateOrNull(last)
    val n = target.positive()
    val valid = n != null && startDate != null && endDate != null && startDate <= endDate &&
        (metric != "종목 중량" || source.isNotBlank()) && (metric != "사용자 지정" || customTitle.trim().isNotBlank())
    AlertDialog(onDismissRequest = close, title = { Text("목표") }, text = {
        Column {
            Selector("종류", metric, goalTypes.map { it to it }) { metric = it }
            if (metric == "종목 중량") Selector("종목", source, exercises.map { it.id to it.nameKo }) { source = it }
            if (metric == "사용자 지정") {
                Field("목표 이름", customTitle, { customTitle = it })
                Field("현재 값 (선택)", customValue, { customValue = it }, true)
            }
            Field("목표 값", target, { target = it }, true)
            Field("시작일 (YYYY-MM-DD)", first, { first = it })
            Field("종료일 (YYYY-MM-DD)", last, { last = it })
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
    }) { Text("저장") } }, dismissButton = { TextButton(onClick = close) { Text("취소") } })
}
