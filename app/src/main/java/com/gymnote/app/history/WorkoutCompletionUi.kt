package com.gymnote.app.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.Workout
import com.gymnote.app.training.WorkoutDesign
import com.gymnote.app.training.elapsed
import com.gymnote.app.ui.gymString
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val design = WorkoutDesign

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutCompletionContent(
    workout: Workout,
    clock: String,
    memo: String,
    onEditTitle: () -> Unit,
    onRate: (Int?) -> Unit,
    onMemo: (String) -> Unit,
    onDetails: () -> Unit,
    onHome: () -> Unit,
) {
    val shape = RoundedCornerShape(design.completionCorner)
    val noteLabel = gymString(R.string.completion_memo_hint)
    BoxWithConstraints(Modifier.fillMaxSize().background(design.background)) {
        val noteHeight = (maxHeight * design.completionMemoHeightFraction).coerceAtLeast(design.completionMemoMin)
        Column(Modifier.fillMaxSize().padding(horizontal = design.inset)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(top = design.completionTop, bottom = design.completionTitleGap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(gymString(R.string.completion_congratulations), color = Color.White,
                    fontSize = design.completionHeading, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    lineHeight = design.completionHeading * 1.16f)
                Row(
                    Modifier.padding(top = design.completionTitleGap)
                        .clip(shape).clickable(role = Role.Button, onClick = onEditTitle)
                        .heightIn(min = design.completionTouch)
                        .padding(horizontal = design.completionGap),
                    horizontalArrangement = Arrangement.spacedBy(design.completionGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(workout.title, Modifier.weight(1f, fill = false), color = design.accent,
                        fontSize = design.completionName, lineHeight = design.completionName * 1.15f,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    CompletionIcon(CompletionGlyph.Pencil, design.muted, Modifier.size(design.completionIcon))
                }
                val date = workout.date.split('-').joinToString(". ") { it.toIntOrNull()?.toString() ?: it } + "."
                FlowRow(
                    Modifier.fillMaxWidth().padding(vertical = design.completionInfoGap),
                    horizontalArrangement = Arrangement.spacedBy(design.completionGap, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(design.completionGap),
                ) {
                    Row(Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(design.completionGap), verticalAlignment = Alignment.CenterVertically) {
                        Text(gymString(R.string.completion_started), color = design.muted, fontSize = design.completionInfoText)
                        CompletionIcon(CompletionGlyph.Calendar, design.muted, Modifier.size(design.completionIcon))
                        CompletionInfo(date)
                    }
                    Row(Modifier.align(Alignment.CenterVertically),
                        horizontalArrangement = Arrangement.spacedBy(design.completionGap), verticalAlignment = Alignment.CenterVertically) {
                        CompletionInfoDivider()
                        CompletionIcon(CompletionGlyph.Clock, design.muted, Modifier.size(design.completionIcon))
                        CompletionInfo(clock)
                        CompletionInfoDivider()
                        CompletionInfo(elapsed(workout.elapsedMs))
                    }
                }
                HorizontalDivider(color = design.completionBorder)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = design.completionRatingGap).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(design.completionRatingSpacing, Alignment.CenterHorizontally),
                ) {
                    for (value in 1..5) {
                        val selected = value == workout.rating
                        val label = gymString(R.string.completion_rating_label, value)
                        Box(
                            Modifier.weight(1f, fill = false).size(design.completionStarTouch).clip(shape)
                                .selectable(selected, role = Role.RadioButton) { onRate(value.takeUnless { selected }) }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            CompletionIcon(CompletionGlyph.Star,
                                if (value <= (workout.rating ?: 0)) design.accent else design.muted,
                                Modifier.fillMaxSize().padding(design.completionStarPadding))
                        }
                    }
                }
                Text(noteLabel, Modifier.align(Alignment.Start).padding(bottom = design.completionGap),
                    color = design.muted, fontSize = design.completionMemoText, fontWeight = FontWeight.Medium,
                    lineHeight = design.completionMemoText * 1.3f)
                BasicTextField(
                    value = memo, onValueChange = onMemo,
                    modifier = Modifier.fillMaxWidth().heightIn(min = noteHeight)
                        .clip(shape).background(design.completionMemoBackground)
                        .border(1.dp, design.completionBorder, shape)
                        .padding(design.completionMemoInset)
                        .semantics { contentDescription = noteLabel },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = Color.White, fontSize = design.completionMemoText, lineHeight = design.completionMemoText * 1.4f,
                    ),
                    cursorBrush = SolidColor(design.accent),
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = design.completionGap, bottom = design.completionButtonsBottom),
                horizontalArrangement = Arrangement.spacedBy(design.completionGap),
            ) {
                CompletionButton(gymString(R.string.details), true, Modifier.weight(1f), onDetails)
                CompletionButton(gymString(R.string.back_home), false, Modifier.weight(1f), onHome)
            }
        }
    }
}

@Composable
private fun CompletionInfoDivider() {
    Spacer(Modifier.width(1.dp).height(design.completionIcon).background(design.completionBorder))
}

@Composable
private fun CompletionInfo(text: String) {
    Text(text, color = Color.White, fontSize = design.completionInfoText, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun CompletionButton(text: String, filled: Boolean, modifier: Modifier, action: () -> Unit) {
    val shape = RoundedCornerShape(design.completionCorner)
    Box(
        modifier.heightIn(min = design.completionButtonHeight).clip(shape)
            .then(if (filled) Modifier.background(design.accent) else Modifier.border(1.5.dp, Color.White, shape))
            .clickable(role = Role.Button, onClick = action).padding(design.completionGap),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (filled) Color.Black else Color.White, fontSize = design.completionButtonText,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

private enum class CompletionGlyph { Calendar, Clock, Pencil, Star }

@Composable
private fun CompletionIcon(glyph: CompletionGlyph, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        val stroke = size.minDimension * .085f
        when (glyph) {
            CompletionGlyph.Calendar -> {
                drawRoundRect(color, point(.12f, .23f), Size(size.width * .76f, size.height * .66f),
                    CornerRadius(stroke), style = Stroke(stroke))
                drawLine(color, point(.13f, .40f), point(.87f, .40f), stroke)
                drawLine(color, point(.33f, .10f), point(.33f, .30f), stroke, StrokeCap.Round)
                drawLine(color, point(.67f, .10f), point(.67f, .30f), stroke, StrokeCap.Round)
            }
            CompletionGlyph.Clock -> {
                drawCircle(color, size.minDimension * .42f, style = Stroke(stroke))
                drawLine(color, point(.50f, .24f), center, stroke, StrokeCap.Round)
                drawLine(color, center, point(.69f, .61f), stroke, StrokeCap.Round)
            }
            CompletionGlyph.Pencil -> {
                fun Path.vertex(x: Float, y: Float) = lineTo(size.width * x, size.height * y)
                drawPath(Path().apply {
                    moveTo(size.width * .13f, size.height * .87f)
                    vertex(.19f, .62f)
                    vertex(.64f, .17f)
                    vertex(.83f, .36f)
                    vertex(.38f, .81f)
                    close()
                    moveTo(size.width * .69f, size.height * .12f)
                    vertex(.77f, .04f)
                    vertex(.96f, .23f)
                    vertex(.88f, .31f)
                    close()
                }, color)
            }
            CompletionGlyph.Star -> {
                val star = Path()
                for (index in 0 until 10) {
                    val angle = index * PI / 5 - PI / 2
                    val radius = size.minDimension * (if (index % 2 == 0) .45f else .24f)
                    val x = center.x + cos(angle).toFloat() * radius
                    val y = center.y + sin(angle).toFloat() * radius
                    if (index == 0) star.moveTo(x, y) else star.lineTo(x, y)
                }
                star.close()
                drawPath(star, color)
                drawPath(star, color, style = Stroke(stroke, join = StrokeJoin.Round))
            }
        }
    }
}
