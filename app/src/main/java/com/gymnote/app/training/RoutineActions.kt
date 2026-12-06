package com.gymnote.app.training

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.ui.window.Dialog
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.MenuIcon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.ui.GymHomeAccent
import com.gymnote.app.ui.GymHomeBackground
import com.gymnote.app.ui.GymHomeSecondary
import com.gymnote.app.ui.gymString

private val heading = Color(0xFF202020)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutineActions(
    title: String, close: () -> Unit, rename: () -> Unit, memo: () -> Unit, copy: () -> Unit, delete: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = close, containerColor = GymHomeBackground, contentColor = Color.White,
        dragHandle = { Box(Modifier.fillMaxWidth().background(heading), contentAlignment = Alignment.Center) {
            BottomSheetDefaults.DragHandle(color = GymHomeSecondary)
        } }) {
        Text(title, Modifier.fillMaxWidth().background(heading).padding(start = 20.dp, end = 20.dp, bottom = 15.dp),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        HorizontalDivider(color = Color(0xFF383838))
        listOf(
            Triple(R.string.rename, "edit", rename), Triple(R.string.routine_note, "note", memo),
            Triple(R.string.duplicate, "copy", copy), Triple(R.string.delete_routine, "delete", delete),
        ).forEach { (label, icon, action) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = action)
                .padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (icon == "note") EntryMark(icon, Color.White, Modifier.size(21.dp))
                else WorkoutActionIcon(icon, Color.White, Modifier.size(21.dp), GymHomeBackground)
                Text(gymString(label), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddRoutineSheet(close: () -> Unit, create: () -> Unit, fromHistory: () -> Unit) {
    TrainingActionSheet(gymString(R.string.add_routine), close) {
        TrainingActionRow(gymString(R.string.create_routine), create) {
            EntryMark("plus", Color.White, Modifier.size(21.dp))
        }
        TrainingActionRow(gymString(R.string.load_from_history), fromHistory) {
            MenuIcon("download", Color.White, Modifier.size(21.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrainingActionSheet(
    title: String, close: () -> Unit, scrollContent: Boolean = true, showClose: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val headerColor = if (showClose) colors.surface else heading
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (showClose) colors.surface else GymHomeBackground,
        contentColor = if (showClose) colors.onSurface else Color.White,
        dragHandle = { Box(Modifier.fillMaxWidth().background(headerColor), contentAlignment = Alignment.Center) {
            BottomSheetDefaults.DragHandle(color = if (showClose) colors.onSurfaceVariant else GymHomeSecondary)
        } }) {
        if (showClose) {
            Row(Modifier.fillMaxWidth().background(headerColor).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val label = gymString(R.string.close)
                IconButton(onClick = close) {
                    EntryMark("close", colors.onSurfaceVariant, Modifier.size(18.dp).semantics { contentDescription = label })
                }
            }
        } else {
            Text(title,
                Modifier.fillMaxWidth().background(headerColor).padding(start = 20.dp, end = 20.dp, bottom = 15.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            HorizontalDivider(color = Color(0xFF383838))
        }
        val body = Modifier.weight(1f, fill = false)
        Column(if (scrollContent) body.verticalScroll(rememberScrollState()) else body) {
            content()
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
internal fun TrainingActionRow(label: String, action: () -> Unit, icon: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = action)
        .padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(21.dp), contentAlignment = Alignment.Center) { icon() }
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun RoutineNameDialog(initial: String, close: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable(initial, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var dismissing by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = !dismissing
    LaunchedEffect(dismissing, visible.isIdle) {
        if (dismissing && visible.isIdle) close()
    }
    Dialog(onDismissRequest = { dismissing = true }) {
        AnimatedVisibility(visibleState = visible,
            enter = fadeIn(tween(GymMotion.popup)) + scaleIn(tween(GymMotion.popup), initialScale = .96f),
            exit = fadeOut(tween(GymMotion.popup)) + scaleOut(tween(GymMotion.popup), targetScale = .96f),
        ) {
            Surface(shape = RoundedCornerShape(28.dp), color = heading, contentColor = Color.White) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    WorkoutActionIcon("edit", Color(0xFFF4CD45), Modifier.size(28.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(gymString(R.string.rename), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    TextField(name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                        label = { Text(gymString(R.string.routine_new_name)) },
                        colors = TextFieldDefaults.colors(focusedContainerColor = heading, unfocusedContainerColor = heading,
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = GymHomeAccent,
                            focusedIndicatorColor = GymHomeAccent, focusedLabelColor = GymHomeAccent))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { dismissing = true }) { Text(gymString(R.string.cancel), color = GymHomeAccent) }
                        TextButton(onClick = { save(name.text.trim()) }, enabled = name.text.isNotBlank() && !dismissing,
                            colors = ButtonDefaults.textButtonColors(contentColor = GymHomeAccent)) {
                            Text(gymString(R.string.confirm))
                        }
                    }
                    LaunchedEffect(Unit) {
                        focus.requestFocus()
                        withFrameNanos { }
                        keyboard?.show()
                    }
                }
            }
        }
    }
}
