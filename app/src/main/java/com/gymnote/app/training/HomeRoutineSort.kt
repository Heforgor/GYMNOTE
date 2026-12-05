package com.gymnote.app.training

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.Workout
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.ui.GymHomeSecondary
import com.gymnote.app.ui.gymString
import java.text.Collator
import java.util.Locale

internal enum class HomeRoutineSort(val key: String, val label: Int, val description: Int) {
    Recent("recent", R.string.routine_recent, R.string.routine_sort_recent_desc),
    Frequency("frequency", R.string.routine_frequency, R.string.routine_sort_frequency_desc),
    Sets("sets", R.string.routine_sort_sets, R.string.routine_sort_sets_desc),
    Volume("volume", R.string.routine_sort_volume, R.string.routine_sort_volume_desc),
    Alphabetical("alphabetical", R.string.routine_sort_alphabet, R.string.routine_sort_alphabet),
    Custom("custom", R.string.routine_sort_custom, R.string.routine_sort_custom);

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: Frequency
    }
}

internal fun orderCustomRoutines(routines: List<Workout>, customOrder: List<String>): List<Workout> {
    val rank = customOrder.withIndex().associate { it.value to it.index }
    return routines.sortedWith(compareBy<Workout> { rank[it.id] ?: Int.MAX_VALUE }
        .thenByDescending { it.createdAt }.thenBy { it.id })
}

internal fun orderHomeRoutines(
    routines: List<Workout>, history: Map<String?, List<Workout>>,
    exercises: List<WorkoutExercise>, sets: List<WorkoutSet>, sort: HomeRoutineSort,
    customOrder: List<String>, options: Map<String, String>
): List<Workout> {
    val latest = history.mapValues { (_, records) ->
        records.maxWithOrNull(compareBy<Workout> { it.date }.thenBy { it.endedAt ?: it.createdAt })
    }
    val recentFirst = compareByDescending<Workout> { latest[it.id]?.date }
        .thenByDescending { latest[it.id]?.let { record -> record.endedAt ?: record.createdAt } }
        .thenByDescending { it.createdAt }.thenBy { it.id }
    return when (sort) {
        HomeRoutineSort.Recent -> routines.sortedWith(recentFirst)
        HomeRoutineSort.Frequency -> routines.sortedWith(
            compareByDescending<Workout> { history[it.id]?.size ?: 0 }.then(recentFirst)
        )
        HomeRoutineSort.Alphabetical -> {
            val collator = Collator.getInstance(Locale.KOREAN)
            routines.sortedWith(compareBy<Workout, String>(collator) { it.title }.then(recentFirst))
        }
        HomeRoutineSort.Sets, HomeRoutineSort.Volume -> {
            val workoutRoutines = history.values.flatten().associate { it.id to it.routineId }
            val exerciseRoutines = exercises.mapNotNull { exercise ->
                workoutRoutines[exercise.workoutId]?.let { exercise.id to it }
            }.toMap()
            val totals = mutableMapOf<String, Double>()
            for (set in sets) {
                val routine = exerciseRoutines[set.instanceId] ?: continue
                if (!countsSet(set, options)) continue
                val amount = if (sort == HomeRoutineSort.Sets) 1.0
                    else (set.weightMg ?: 0L).toDouble() * (set.reps ?: 0)
                totals[routine] = (totals[routine] ?: 0.0) + amount
            }
            routines.sortedWith(compareByDescending<Workout> { totals[it.id] ?: 0.0 }.then(recentFirst))
        }
        HomeRoutineSort.Custom -> orderCustomRoutines(routines, customOrder)
    }
}

internal data class HomeRoutineChoice(val label: Int, val description: Int? = null)

@Composable
internal fun HomeRoutineSortSheet(
    current: HomeRoutineSort, close: () -> Unit, select: (HomeRoutineSort) -> Unit
) {
    HomeRoutineChoiceSheet(
        title = R.string.routine_sort_title,
        choices = HomeRoutineSort.entries.map { HomeRoutineChoice(it.label, it.description) },
        selectedIndex = current.ordinal,
        close = close,
        select = { select(HomeRoutineSort.entries[it]) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeRoutineChoiceSheet(
    title: Int, choices: List<HomeRoutineChoice>, selectedIndex: Int, close: () -> Unit, select: (Int) -> Unit
) {
    val type = MaterialTheme.typography
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = Color(0xFF141414),
        contentColor = Color.White,
        scrimColor = Color.Black.copy(alpha = 0.50f),
        dragHandle = null
    ) {
        Column(Modifier.fillMaxWidth().background(Color(0xFF1C1C1C))) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp)
                    .size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF929292))
            )
            Text(gymString(title),
                Modifier.padding(start = 23.dp, top = 9.dp, bottom = 12.dp),
                style = type.titleLarge, fontWeight = FontWeight.Bold)
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Color(0xFF454545))
        }
        LazyColumn(
            Modifier.fillMaxWidth().selectableGroup(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 53.dp)
        ) {
            items(choices.size) { index ->
                val option = choices[index]
                val selected = index == selectedIndex
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp)
                        .selectable(selected, role = Role.RadioButton) { select(index) }
                        .padding(horizontal = 28.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(29.dp)
                ) {
                    Canvas(Modifier.size(18.dp)) {
                        drawCircle(Color.White, radius = 7.7.dp.toPx(), style = Stroke(1.8.dp.toPx()))
                        if (selected) drawCircle(Color.White, radius = 3.9.dp.toPx())
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(gymString(option.label), style = type.titleMedium, fontWeight = FontWeight.Bold)
                        option.description?.let { description ->
                            Text(gymString(description), style = type.bodyMedium, color = GymHomeSecondary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeRoutineOrderSheet(routines: List<Workout>, close: () -> Unit, save: (List<String>) -> Unit) {
    var order by remember(routines) { mutableStateOf(routines) }
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF181818), contentColor = Color.White
    ) {
        Text(gymString(R.string.routine_order_edit), Modifier.padding(horizontal = 20.dp),
            style = MaterialTheme.typography.titleLarge)
        if (order.isEmpty()) {
            Text(gymString(R.string.no_routines), Modifier.padding(20.dp), color = GymHomeSecondary)
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            itemsIndexed(order, key = { _, row -> row.id }) { index, row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title, Modifier.weight(1f))
                    for (step in listOf(-1, 1)) {
                        val destination = index + step
                        val label = gymString(if (step < 0) R.string.routine_order_up else R.string.routine_order_down, row.title)
                        IconButton(enabled = destination in order.indices, onClick = {
                            order = order.toMutableList().apply { add(destination, removeAt(index)) }
                        }, modifier = Modifier.semantics { contentDescription = label }) {
                            Text(if (step < 0) "↑" else "↓")
                        }
                    }
                }
            }
        }
        Button(onClick = { save(order.map { it.id }) }, enabled = order.isNotEmpty(),
            modifier = Modifier.align(Alignment.End).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(gymString(R.string.save))
        }
    }
}
