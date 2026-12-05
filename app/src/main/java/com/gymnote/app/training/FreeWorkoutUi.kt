package com.gymnote.app.training

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.gymnote.app.R
import com.gymnote.app.ui.gymString

@Composable
internal fun FreeWorkoutHeader(title: String, back: () -> Unit, closeOrdering: (() -> Unit)? = null, more: () -> Unit) {
    val d = WorkoutDesign
    Row(
        Modifier.fillMaxWidth().heightIn(min = d.headerHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val label = gymString(R.string.back).removePrefix("‹ ")
        IconButton(onClick = back, modifier = Modifier.size(d.touchSize)) {
            Canvas(Modifier.size(d.iconSize).semantics { contentDescription = label }) {
                val joint = Offset(size.width * .30f, center.y)
                val width = d.iconStroke.toPx()
                drawLine(d.text, Offset(size.width * .66f, size.height * .16f), joint, width, cap = StrokeCap.Round)
                drawLine(d.text, joint, Offset(size.width * .66f, size.height * .84f), width, cap = StrokeCap.Round)
            }
        }
        Text(title, Modifier.weight(1f), color = d.text, fontWeight = d.titleWeight,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = d.titleSize, lineHeight = d.titleSize * 1.25f),
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (closeOrdering == null) FreeWorkoutMore(open = more)
        else IconButton(onClick = closeOrdering, modifier = Modifier.size(d.touchSize)) {
            val label = gymString(R.string.reorder_done)
            EntryMark("close", d.muted, Modifier.size(d.iconSize).semantics { contentDescription = label })
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun FreeWorkoutMore(onLongClick: (() -> Unit)? = null, open: () -> Unit) {
    val d = WorkoutDesign
    val label = gymString(R.string.more)
    val glyph: @Composable () -> Unit = {
        Canvas(Modifier.size(d.dotsSize).semantics { contentDescription = label }) {
            for (dot in 1..3) drawCircle(d.text, radius = size.width * .09f,
                center = Offset(size.width * dot / 4, center.y))
        }
    }
    if (onLongClick == null) IconButton(onClick = open, modifier = Modifier.size(d.touchSize)) { glyph() }
    else Box(Modifier.size(d.touchSize).clip(CircleShape).combinedClickable(role = Role.Button,
        onClick = open, onLongClick = onLongClick, onLongClickLabel = gymString(R.string.reorder)),
        contentAlignment = Alignment.Center) { glyph() }
}

@Composable
internal fun FreeWorkoutActions(hasExercises: Boolean, started: Boolean, add: () -> Unit, primary: () -> Unit) {
    val d = WorkoutDesign
    Row(
        Modifier.fillMaxWidth().padding(start = d.inset, end = d.inset, top = d.buttonTop, bottom = d.buttonBottom),
        horizontalArrangement = Arrangement.spacedBy(d.buttonGap)
    ) {
        if (hasExercises) FreeWorkoutAction(
            if (started) R.string.finish_workout else R.string.start_button,
            d.accent, primary, Modifier.weight(1f), flag = started, play = !started
        )
        FreeWorkoutAction(R.string.add_exercises, if (hasExercises) Color.White else d.accent, add, Modifier.weight(1f))
    }
}

@Composable
private fun FreeWorkoutAction(
    label: Int, background: Color, click: () -> Unit, modifier: Modifier, flag: Boolean = false, play: Boolean = false
) {
    val d = WorkoutDesign
    Button(
        onClick = click, modifier = modifier.heightIn(min = d.buttonHeight),
        shape = RoundedCornerShape(d.buttonCorner),
        colors = ButtonDefaults.buttonColors(containerColor = background, contentColor = Color.Black),
        contentPadding = PaddingValues(horizontal = d.buttonIconGap, vertical = d.buttonTop)
    ) {
        Canvas(Modifier.size(d.iconSize)) {
            val u = size.width / 24
            if (play) {
                drawPath(playTriangle(size.width, size.height), Color.Black)
            } else if (flag) {
                drawLine(Color.Black, Offset(4 * u, 3 * u), Offset(4 * u, 22 * u), d.iconStroke.toPx(), cap = StrokeCap.Round)
                val cloth = Path().apply {
                    moveTo(4 * u, 4 * u)
                    cubicTo(10 * u, 0f, 14 * u, 7 * u, 21 * u, 3 * u)
                    lineTo(21 * u, 15 * u)
                    cubicTo(14 * u, 19 * u, 10 * u, 12 * u, 4 * u, 16 * u)
                    close()
                }
                drawPath(cloth, Color.Black)
            } else {
                drawLine(Color.Black, Offset(4 * u, center.y), Offset(20 * u, center.y), d.iconStroke.toPx(), cap = StrokeCap.Round)
                drawLine(Color.Black, Offset(center.x, 4 * u), Offset(center.x, 20 * u), d.iconStroke.toPx(), cap = StrokeCap.Round)
            }
        }
        Spacer(Modifier.width(d.buttonIconGap))
        Text(gymString(label).removePrefix("＋ "), fontWeight = d.buttonWeight,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = d.buttonSize, lineHeight = d.buttonSize * 1.2f))
    }
}


@Composable
internal fun FreeWorkoutStartDialog(close: () -> Unit, start: () -> Unit) {
    val d = WorkoutDesign
    val type = MaterialTheme.typography
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(d.startDialogCorner), color = d.background, contentColor = d.text) {
            Column(Modifier.fillMaxWidth().padding(d.startDialogPadding)) {
                Canvas(Modifier.align(Alignment.CenterHorizontally).size(d.iconSize)) {
                    drawPath(playTriangle(size.width, size.height), d.accent)
                }
                Text(gymString(R.string.start_workout), Modifier.align(Alignment.CenterHorizontally)
                    .padding(top = d.startDialogGap), style = type.titleLarge.copy(fontSize = d.titleSize),
                    fontWeight = d.titleWeight)
                Text(gymString(R.string.free_workout_start_prompt), Modifier.padding(vertical = d.startDialogGap),
                    style = type.bodyLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = close) { Text(gymString(R.string.cancel), color = d.muted) }
                    TextButton(onClick = start) { Text(gymString(R.string.confirm), color = d.accent) }
                }
            }
        }
    }
}

@Composable
internal fun WorkoutStopDialog(close: () -> Unit, confirm: () -> Unit) {
    val d = WorkoutDesign
    val type = MaterialTheme.typography
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(d.stopDialogDim) }
        Surface(
            modifier = Modifier.widthIn(max = d.stopDialogMaxWidth).fillMaxWidth(d.stopDialogWidthFraction),
            color = d.stopDialogBackground,
            contentColor = d.text,
            shape = RoundedCornerShape(d.stopDialogCorner),
        ) {
            Column(Modifier.fillMaxWidth().padding(d.stopDialogInset),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(d.stopDialogIcon)
                    .background(d.stopDialogYellow, RoundedCornerShape(d.stopDialogIconCorner)))
                Text(gymString(R.string.workout_stop_dialog_title),
                    Modifier.fillMaxWidth().padding(top = d.stopDialogTitleGap),
                    textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                    style = type.headlineSmall.copy(fontSize = d.stopDialogTitle, lineHeight = d.stopDialogTitle * 1.15f))
                Text(gymString(R.string.workout_stop_dialog_body),
                    Modifier.fillMaxWidth().padding(top = d.stopDialogBodyGap),
                    textAlign = TextAlign.Center, color = d.stopDialogBodyColor,
                    style = type.bodyLarge.copy(fontSize = d.stopDialogBody, lineHeight = d.stopDialogLine))
                Row(Modifier.fillMaxWidth().padding(top = d.stopDialogActionGap),
                    horizontalArrangement = Arrangement.spacedBy(d.stopDialogButtonGap, Alignment.End)) {
                    StopDialogAction(gymString(R.string.cancel), close)
                    StopDialogAction(gymString(R.string.confirm), confirm)
                }
            }
        }
    }
}

@Composable
private fun StopDialogAction(label: String, action: () -> Unit) {
    val d = WorkoutDesign
    Box(Modifier.sizeIn(minWidth = d.stopDialogActionWidth, minHeight = d.touchSize)
        .clickable(role = Role.Button, onClick = action), contentAlignment = Alignment.Center) {
        Text(label, color = d.accent, fontSize = d.stopDialogButton, fontWeight = FontWeight.Bold)
    }
}

internal fun playTriangle(width: Float, height: Float) = Path().apply {
    moveTo(width * .22f, height * .08f)
    quadraticTo(width * .14f, height * .03f, width * .14f, height * .17f)
    lineTo(width * .14f, height * .83f)
    quadraticTo(width * .14f, height * .97f, width * .25f, height * .9f)
    lineTo(width * .86f, height * .55f)
    quadraticTo(width * .95f, height * .5f, width * .86f, height * .44f)
    close()
}
