package com.gymnote.app.training

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.ExerciseVisualAsset
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.isCardio
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun OverviewExerciseSwipe(
    open: Boolean, enabled: Boolean, onReveal: (Boolean) -> Unit, onReplace: () -> Unit, onRemove: () -> Unit,
    modifier: Modifier = Modifier, content: @Composable () -> Unit,
) {
    val actionWidth = 64.dp
    val gap = 4.dp
    val width = with(LocalDensity.current) { ((actionWidth + gap) * 2).toPx() }
    val offset = remember { Animatable(0f) }
    var dragged by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }
    val drag = rememberDraggableState { delta ->
        dragged = ((dragged ?: offset.value) + delta).coerceIn(-width, 0f)
    }
    LaunchedEffect(open, dragging, width) {
        if (!dragging) {
            dragged?.let { offset.snapTo(it) }
            dragged = null
            offset.animateTo(if (open) -width else 0f, tween(GymMotion.expand))
        }
    }
    val x = dragged ?: offset.value
    Box(modifier.fillMaxWidth().clipToBounds()) {
        if (x < 0f) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                Row(Modifier.fillMaxHeight().padding(end = WorkoutDesign.cardInset),
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    listOf(Triple("replace", R.string.replace, onReplace), Triple("trash", R.string.remove, onRemove))
                        .forEach { (icon, label, action) ->
                            Column(Modifier.width(actionWidth).fillMaxHeight().clip(RoundedCornerShape(WorkoutDesign.rowCorner))
                                .background(if (icon == "replace") Color(0xFF29321D) else Color(0xFF50282C))
                                .clickable(enabled = open && !dragging, role = Role.Button, onClick = action),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                EntryMark(icon, Color.White, Modifier.size(22.dp))
                                Text(gymString(label), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                }
            }
        }
        Box(Modifier.offset { IntOffset(x.roundToInt(), 0) }
            .draggable(drag, Orientation.Horizontal, enabled = enabled,
                onDragStarted = {
                    dragging = true
                    dragged = offset.value
                    if (!open) onReveal(false)
                },
                onDragStopped = { velocity ->
                    val position = dragged ?: offset.value
                    onReveal(if (velocity < -width * 4) true else if (velocity > width * 4) false else position < -width * .42f)
                    dragging = false
                })) {
            content()
        }
    }
}

@Composable
internal fun SetRowSwipe(
    enabled: Boolean, onDelete: () -> Unit, onCopy: () -> Unit,
    modifier: Modifier = Modifier, content: @Composable () -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    val delete by rememberUpdatedState(onDelete)
    val copy by rememberUpdatedState(onCopy)
    LaunchedEffect(enabled) { if (!enabled) offset = 0f }
    Box(modifier.fillMaxWidth().clipToBounds().pointerInput(enabled) {
        if (!enabled) return@pointerInput
        detectHorizontalDragGestures(
            onDragCancel = { offset = 0f },
            onDragEnd = {
                val distance = offset
                offset = 0f
                val threshold = 88.dp.toPx().coerceIn(size.width * .28f, size.width * .45f)
                if (distance >= threshold) copy()
                else if (distance <= -threshold) delete()
            },
        ) { _, delta ->
            val limit = size.width * .5f
            offset = (offset + delta).coerceIn(-limit, limit)
        }
    }) {
        if (offset != 0f) {
            val deleting = offset < 0f
            Box(Modifier.matchParentSize().background(if (deleting) Color(0xFF9D303B) else Color(0xFF286C41))
                .padding(horizontal = 24.dp),
                contentAlignment = if (deleting) Alignment.CenterEnd else Alignment.CenterStart) {
                EntryMark(if (deleting) "trash" else "copy", Color.White, Modifier.size(22.dp))
            }
        }
        Box(Modifier.absoluteOffset { IntOffset(offset.roundToInt(), 0) }) { content() }
    }
}

@Composable
internal fun ExerciseReplacementDialog(
    db: GymDatabase, item: WorkoutExercise, visuals: Map<String, ExerciseVisualAsset>,
    close: () -> Unit, more: () -> Unit, confirm: (String) -> Unit,
) {
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(emptyList())
    val candidates = remember(catalog, item) {
        val primary = muscles(item.primaryMuscle).toSet()
        val secondary = muscles(item.secondaryMuscle).toSet()
        catalog.asSequence().filter { it.id != item.exerciseId && it.deletedAt == null && !it.isCardio }
            .map { exercise ->
                val targets = muscles(exercise.primaryMuscle).toSet()
                val assistance = muscles(exercise.secondaryMuscle).toSet()
                val score = 4 * targets.intersect(primary).size + 2 * targets.intersect(secondary).size +
                    2 * assistance.intersect(primary).size + assistance.intersect(secondary).size
                exercise to score
            }.filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<com.gymnote.app.data.Exercise, Int>> { it.second }
                .thenBy { it.first.equipment != item.equipment }.thenBy { it.first.nameKo })
            .take(10).map { it.first }.toList()
    }
    val pager = rememberPagerState { candidates.size }
    val scope = rememberCoroutineScope()
    val d = WorkoutEntryDesign
    var dismissing by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = !dismissing
    LaunchedEffect(dismissing, visible.isIdle) { if (dismissing && visible.isIdle) close() }
    Dialog(onDismissRequest = { dismissing = true }) {
        AnimatedVisibility(visibleState = visible,
            enter = fadeIn(tween(GymMotion.popup)) + scaleIn(tween(GymMotion.popup), initialScale = .96f),
            exit = fadeOut(tween(GymMotion.popup)) + scaleOut(tween(GymMotion.popup), targetScale = .96f),
        ) {
            Surface(shape = RoundedCornerShape(d.sheetCorner), color = d.background, contentColor = d.text) {
                Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    EntryMark("replace", d.yellow, Modifier.size(27.dp))
                    Text(gymString(R.string.replace_exercise), Modifier.padding(vertical = 10.dp),
                        style = MaterialTheme.typography.titleLarge)
                    if (candidates.isEmpty()) {
                        Text(gymString(R.string.no_matching_exercises), Modifier.padding(vertical = 20.dp), color = d.muted)
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                                enabled = pager.currentPage > 0) {
                                val label = gymString(R.string.previous_exercise).removePrefix("‹ ")
                                EntryMark("back", d.text, Modifier.size(20.dp).semantics { contentDescription = label })
                            }
                            HorizontalPager(state = pager, modifier = Modifier.weight(1f), verticalAlignment = Alignment.Top,
                                key = { candidates[it].id }) { page ->
                                val exercise = candidates[page]
                                val asset = visuals[exercise.id]
                                val title = exercise.displayName()
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                                    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                                        val expanded = (asset?.guide != null || asset?.gif != null) && page == pager.settledPage
                                        ZoomableExerciseThumbnail(exercise, title, asset,
                                            if (expanded) Modifier.fillMaxSize() else Modifier.size(145.dp),
                                            guideSize = if (expanded) 512 else 224)
                                    }
                                }
                            }
                            IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                                enabled = pager.currentPage < candidates.lastIndex) {
                                val label = gymString(R.string.entry_next_exercise).removeSuffix(" ›")
                                EntryMark("next", d.text, Modifier.size(20.dp).semantics { contentDescription = label })
                            }
                        }
                        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(candidates.size) { page ->
                                Box(Modifier.size(5.dp).background(if (pager.currentPage == page) d.yellow else d.muted, CircleShape))
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { dismissing = true }) { Text(gymString(R.string.cancel), color = d.muted) }
                        TextButton(onClick = more, enabled = !dismissing) { Text(gymString(R.string.more), color = d.accent) }
                        TextButton(onClick = { candidates.getOrNull(pager.currentPage)?.let { confirm(it.id) } },
                            enabled = candidates.isNotEmpty() && !pager.isScrollInProgress && !dismissing) {
                            Text(gymString(R.string.confirm))
                        }
                    }
                }
            }
        }
    }
}
