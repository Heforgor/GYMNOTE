package com.gymnote.app.training

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.gymnote.app.data.RoutineChange
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import com.gymnote.app.R
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.motionClick

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryOptionSheet(
    title: String, close: () -> Unit, visible: Boolean = true,
    footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val d = WorkoutEntryDesign
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mounted by remember { mutableStateOf(visible) }
    LaunchedEffect(visible) {
        if (visible) {
            if (mounted && sheet.isVisible) sheet.show()
            mounted = true
        } else if (mounted) {
            sheet.hide()
            mounted = false
        }
    }
    if (!mounted && !visible) return
    ModalBottomSheet(
        onDismissRequest = close, sheetState = sheet,
        shape = RoundedCornerShape(topStart = d.sheetCorner, topEnd = d.sheetCorner),
        containerColor = d.sheetBody, contentColor = d.text, scrimColor = Color.Black.copy(alpha = .62f),
        dragHandle = null
    ) {
        val heightLimit = if (footer == null) Modifier else Modifier.layout { measurable, constraints ->
            val cap = if (constraints.hasBoundedHeight)
                (constraints.maxHeight * .9f).toInt().coerceAtLeast(constraints.minHeight)
            else constraints.maxHeight
            val placeable = measurable.measure(constraints.copy(maxHeight = cap))
            layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        Column(Modifier.fillMaxWidth().then(heightLimit)) {
            Column(Modifier.fillMaxWidth().background(d.sheetHeader)) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = d.sheetGap)
                    .size(d.timerHandleWidth, d.timerHandleHeight).background(d.muted, CircleShape))
                Text(title, Modifier.padding(horizontal = d.inset, vertical = d.sheetGap),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                HorizontalDivider(color = d.cell)
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(bottom = d.sheetGap), content = content)
            if (footer != null) footer()
        }
    }
}

@Composable
internal fun EntryOptionRow(
    mark: String, label: String, subtitle: String = "", smallSubtitle: Boolean = false,
    enabled: Boolean = true, select: () -> Unit,
) {
    val d = WorkoutEntryDesign
    Row(Modifier.fillMaxWidth().heightIn(min = if (subtitle.isBlank()) d.sheetRow else d.sheetRowWithSubtitle)
        .motionClick(enabled = enabled, onClick = select).padding(horizontal = d.inset, vertical = d.headingGap),
        verticalAlignment = Alignment.CenterVertically) {
        val color = if (enabled) d.text else d.muted
        EntryMark(mark, color, Modifier.size(d.sheetIcon))
        Column(Modifier.padding(start = d.sheetIconGap)) {
            Text(label, color = color, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = d.headingGap),
                color = d.muted, style = if (smallSubtitle) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun RoutineChangesSheet(changes: List<RoutineChange>, close: () -> Unit, update: () -> Unit, saveNew: () -> Unit) {
    val d = WorkoutEntryDesign
    EntryOptionSheet(gymString(R.string.update_routine), close, footer = {
        HorizontalDivider(color = d.cell)
        EntryOptionRow("pencil", gymString(R.string.update_existing), gymString(R.string.routine_update_description),
            smallSubtitle = true, select = update)
        EntryOptionRow("plus", gymString(R.string.save_new_routine), gymString(R.string.routine_save_new_description),
            smallSubtitle = true, select = saveNew)
        EntryOptionRow("check", gymString(R.string.keep_routine), gymString(R.string.routine_keep_description),
            smallSubtitle = true, select = close)
    }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = d.inset, vertical = d.sheetGap),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            changes.forEach { change ->
                Column(Modifier.fillMaxWidth().background(Color(0xFF242424), RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(change.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    change.values.forEach { values ->
                        values.label?.let { Text(it, color = d.muted, style = MaterialTheme.typography.labelMedium) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(values.before, Modifier.weight(1f), color = d.muted, style = MaterialTheme.typography.bodyMedium)
                            Text("→", color = d.muted)
                            Text(values.after, Modifier.weight(1f), color = d.accent, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Text(gymString(R.string.update_routine_prompt), color = d.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun EntryRecentRecords(records: List<RecentSetGroup>, unit: String, enabled: Boolean, choose: (RecentSetGroup) -> Unit) {
    val d = WorkoutEntryDesign
    HorizontalDivider(color = d.cell)
    Text(gymString(R.string.show_recent_exercise), Modifier.padding(vertical = d.sheetGap),
        color = d.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (records.isEmpty()) {
        Text(gymString(R.string.no_recent_exercise), color = d.muted, fontWeight = FontWeight.SemiBold)
    } else LazyRow(horizontalArrangement = Arrangement.spacedBy(d.recentColumnGap)) {
        items(records, key = { it.workoutId }) { record ->
            Column(Modifier.widthIn(min = d.recentColumnWidth).width(IntrinsicSize.Max)
                .clickable(enabled = enabled, role = Role.Button) { choose(record) }.padding(bottom = d.sheetGap)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d.headingGap)) {
                    Box(Modifier.size(d.recentDot).background(d.accent, CircleShape))
                    Text(record.date.split('-').joinToString(". ") { it.toIntOrNull()?.toString() ?: it } + ".",
                        color = d.text, fontWeight = FontWeight.Bold)
                }
                record.sets.forEachIndexed { index, set ->
                    Row(Modifier.heightIn(min = d.recentRowHeight), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(d.headingGap)) {
                        Text((index + 1).toString(), Modifier.width(d.sheetIcon), color = d.text, fontWeight = FontWeight.Bold)
                        Text("−", color = d.yellow)
                        Text(displayWeight(set.weightMg, unit).ifBlank { "—" }, color = d.text, fontSize = d.cellText)
                        Text(unit, color = d.muted, style = MaterialTheme.typography.labelSmall)
                        Text(set.reps?.toString() ?: "—", color = d.text, fontSize = d.cellText)
                        Text(gymString(R.string.reps_short), color = d.muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
internal fun EntryReplaceSetsDialog(replacing: Boolean, close: () -> Unit, confirm: () -> Unit) {
    val d = WorkoutEntryDesign
    var dismissing by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = !dismissing
    LaunchedEffect(dismissing, visible.isIdle) {
        if (dismissing && visible.isIdle) close()
    }
    Dialog(onDismissRequest = { if (!replacing) dismissing = true }) {
        AnimatedVisibility(visibleState = visible,
            enter = fadeIn(tween(GymMotion.popup)) + scaleIn(tween(GymMotion.popup), initialScale = .96f),
            exit = fadeOut(tween(GymMotion.popup)) + scaleOut(tween(GymMotion.popup), targetScale = .96f),
        ) {
            Surface(shape = RoundedCornerShape(d.sheetCorner), color = d.background, contentColor = d.text) {
                Column(Modifier.fillMaxWidth().padding(d.inset)) {
                    EntryMark("replace", d.yellow, Modifier.align(Alignment.CenterHorizontally).size(d.icon))
                    Text(gymString(R.string.entry_replace_sets), Modifier.align(Alignment.CenterHorizontally)
                        .padding(vertical = d.sheetGap), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(gymString(R.string.entry_replace_sets_prompt), style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth().padding(top = d.sheetGap), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { dismissing = true }, enabled = !replacing && !dismissing,
                            colors = ButtonDefaults.textButtonColors(contentColor = d.muted)) { Text(gymString(R.string.cancel)) }
                        TextButton(onClick = confirm, enabled = !replacing && !dismissing,
                            colors = ButtonDefaults.textButtonColors(contentColor = d.accent)) { Text(gymString(R.string.confirm)) }
                    }
                }
            }
        }
    }
}
