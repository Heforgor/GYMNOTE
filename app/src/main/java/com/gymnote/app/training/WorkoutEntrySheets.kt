package com.gymnote.app.training

import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import com.gymnote.app.R
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.motionClick

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntryOptionSheet(
    title: String, close: () -> Unit, visible: Boolean = true, content: @Composable ColumnScope.() -> Unit,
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
        Column(Modifier.fillMaxWidth().background(d.sheetHeader)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top = d.sheetGap)
                .size(d.timerHandleWidth, d.timerHandleHeight).background(d.muted, CircleShape))
            Text(title, Modifier.padding(horizontal = d.inset, vertical = d.sheetGap),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            HorizontalDivider(color = d.cell)
        }
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
            .padding(bottom = d.sheetGap), content = content)
    }
}

@Composable
internal fun EntryOptionRow(mark: String, label: String, subtitle: String = "", select: () -> Unit) {
    val d = WorkoutEntryDesign
    Row(Modifier.fillMaxWidth().heightIn(min = if (subtitle.isBlank()) d.sheetRow else d.sheetRowWithSubtitle)
        .motionClick(onClick = select).padding(horizontal = d.inset, vertical = d.headingGap),
        verticalAlignment = Alignment.CenterVertically) {
        EntryMark(mark, d.text, Modifier.size(d.sheetIcon))
        Column(Modifier.padding(start = d.sheetIconGap)) {
            Text(label, color = d.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = d.headingGap),
                color = d.muted, style = MaterialTheme.typography.bodyMedium)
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
internal fun EntryReplaceSetsDialog(close: () -> Unit, confirm: () -> Unit) {
    val d = WorkoutEntryDesign
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(d.sheetCorner), color = d.background, contentColor = d.text) {
            Column(Modifier.fillMaxWidth().padding(d.inset)) {
                EntryMark("replace", d.yellow, Modifier.align(Alignment.CenterHorizontally).size(d.icon))
                Text(gymString(R.string.entry_replace_sets), Modifier.align(Alignment.CenterHorizontally)
                    .padding(vertical = d.sheetGap), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(gymString(R.string.entry_replace_sets_prompt), style = MaterialTheme.typography.bodyLarge)
                Row(Modifier.fillMaxWidth().padding(top = d.sheetGap), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = close) { Text(gymString(R.string.cancel), color = d.muted) }
                    TextButton(onClick = confirm) { Text(gymString(R.string.confirm), color = d.accent) }
                }
            }
        }
    }
}
