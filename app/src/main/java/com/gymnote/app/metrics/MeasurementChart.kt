package com.gymnote.app.metrics

import androidx.compose.foundation.Canvas
import com.gymnote.app.ui.GraphMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.popupBackground
import com.gymnote.app.R
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private val d = StatsDesign

internal data class Measurement(
    val date: LocalDate, val value: Double, val time: Double = date.toEpochDay().toDouble(),
    val workouts: Int? = null, val through: LocalDate? = null,
)

@Composable
internal fun MeasurementChart(
    points: List<Measurement>, ink: Color, unit: String, bars: Boolean = false,
    stepped: Boolean = false,
    themedTooltip: Boolean = false,
    dateLabel: (LocalDate) -> String = { it.statsDate() },
) {
    val tooltip = if (themedTooltip) popupBackground(d.tooltip) else d.tooltip
    GraphMotion(points to ink) { (data, color) -> MeasurementPlot(data, color, unit, bars, stepped, tooltip, dateLabel) }
}

@Composable
private fun MeasurementPlot(
    points: List<Measurement>, ink: Color, unit: String, bars: Boolean, stepped: Boolean, tooltip: Color,
    dateLabel: (LocalDate) -> String,
) {
    if (points.isEmpty()) {
        Text(com.gymnote.app.ui.gymString(com.gymnote.app.R.string.no_measurements),
            color = d.muted, fontSize = d.body, modifier = Modifier.padding(vertical = d.chartGap))
        return
    }
    var selected by remember(points) { mutableIntStateOf(-1) }
    val from = if (bars) 0.0 else points.minOf { it.value }
    val to = points.maxOf { it.value }
    val span = (to - from).takeIf { it > 0 } ?: maxOf(1.0, to * .08)
    val baseStep = 10.0.pow(floor(log10(span / 4)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * baseStep >= span / 4 } * baseStep
    val lower = if (bars) 0.0 else floor((from - if (from == to) span / 2 else 0.0) / step) * step
    val upper = ceil((to + if (from == to) span / 2 else 0.0) / step) * step
    val ticks = ((upper - lower) / step).roundToInt().coerceAtLeast(1)
    val volumePeriods = points.first().workouts != null
    val minTime = points.minOf { it.time }
    val maxTime = points.maxOf { it.time }
    val fractions = remember(points, minTime, maxTime) {
        points.mapIndexed { index, point ->
            if (volumePeriods) (index + .5f) / points.size
            else if (maxTime == minTime) .5f else ((point.time - minTime) / (maxTime - minTime)).toFloat()
        }
    }
    val selectedByFraction = remember(points, fractions) {
        { fraction: Float -> selected = fractions.indices.minByOrNull { abs(fractions[it] - fraction) } ?: -1 }
    }
    val labelIndices = remember(points, fractions) {
        if (points.size <= 1) listOf(0) else buildList {
            add(0)
            for (i in 1 until points.lastIndex) {
                if (fractions[i] - fractions[last()] >= .15f && 1f - fractions[i] >= .13f) add(i)
            }
            if (points.last().date != points[first()].date) add(points.lastIndex)
        }
    }
    val measurer = rememberTextMeasurer()
    val axisStyle = LocalTextStyle.current.copy(fontSize = d.axis)
    val density = LocalDensity.current
    fun tickLabel(tick: Double) = if (abs(tick) >= 1000) "${(tick / 1000).fmt()}k" else tick.fmt(2)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = this.maxWidth
        val height = (width * d.measurementRatio).coerceIn(d.minChart, d.maxChart)
        val xStart = if (volumePeriods) with(density) {
            val widest = (0..ticks).maxOf { i ->
                measurer.measure(tickLabel(lower + (upper - lower) * i / ticks), axisStyle).size.width
            }
            (widest.toDp() + 6.dp).coerceIn(d.measurementAxis, maxOf(d.measurementAxis, width / 3))
        } else d.measurementAxis
        val xEnd = d.detailPadding
        val spanX = (width - xStart - xEnd).coerceAtLeast(1.dp)
        val xAt = { i: Int -> xStart + spanX * fractions[i] }
        val yAt = { value: Double ->
            val ratio = ((value - lower) / (upper - lower).coerceAtLeast(step)).toFloat().coerceIn(0f, 1f)
            d.chartGap + height * (1f - ratio)
        }
        val bottom = yAt(lower)
        val labelWidth = (d.measurementTipWidth / 2).coerceAtMost(width)
        val visibleLabels = if (!volumePeriods) labelIndices else {
            val count = (spanX / labelWidth).toInt().coerceIn(1, points.size)
            if (count == 1) listOf(0) else List(count) { (it * points.lastIndex.toFloat() / (count - 1)).roundToInt() }
        }
        Box(Modifier.fillMaxWidth().height(bottom + d.axisFooter)) {
            Canvas(Modifier.matchParentSize().chartScrub(xStart, xEnd, drag = true, onFraction = selectedByFraction)) {
                for (i in 0..ticks) {
                    val y = yAt(lower + (upper - lower) * i / ticks).toPx()
                    drawLine(d.divider, Offset(xStart.toPx(), y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                val positions = points.mapIndexed { i, point -> Offset(xAt(i).toPx(), yAt(point.value).toPx()) }
                if (bars) {
                    val barWidth = (spanX / points.size * .55f).coerceAtMost(d.detailIcon).toPx()
                    positions.forEachIndexed { i, p ->
                        if (points[i].value > 0) {
                            val barHeight = bottom.toPx() - p.y
                            drawRoundRect(ink, Offset(p.x - barWidth / 2, p.y), Size(barWidth, barHeight),
                                CornerRadius(minOf(barHeight, barWidth) / 4))
                        }
                    }
                } else {
                    positions.zipWithNext().forEach { (p, q) ->
                        val corner = if (stepped) Offset(q.x, p.y) else p
                        if (stepped) drawLine(ink, p, corner, d.detailStroke.toPx(), cap = StrokeCap.Round)
                        drawLine(ink, corner, q, d.detailStroke.toPx(), cap = StrokeCap.Round)
                    }
                    positions.forEach { p ->
                        drawCircle(ink, d.measurementPoint.toPx(), p)
                        drawCircle(d.background, (d.measurementPoint - d.detailStroke).toPx(), p)
                    }
                }
                if (selected in positions.indices) {
                    val p = positions[selected]
                    drawLine(d.muted, Offset(p.x, d.chartGap.toPx()), Offset(p.x, bottom.toPx()), 1.dp.toPx())
                    drawCircle(ink, d.measurementPoint.toPx(), p)
                }
            }
            for (i in 0..ticks) {
                val tick = lower + (upper - lower) * i / ticks
                val label = tickLabel(tick)
                Text(label, Modifier.offset(y = yAt(tick) - d.detailGap), color = d.muted, fontSize = d.axis)
            }
            visibleLabels.forEach { i ->
                val x = (xAt(i) - labelWidth / 2).coerceIn(0.dp, (width - labelWidth).coerceAtLeast(0.dp))
                Text(dateLabel(points[i].date), Modifier.offset(x, bottom + d.detailGap).width(labelWidth),
                    color = d.muted, fontSize = d.axis, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
            }
            if (bars) for (i in points.indices) {
                val p = points[i]
                val label = p.value.fmt()
                val valueWidth = if (volumePeriods) spanX / points.size else labelWidth
                if (p.value <= 0 || (!volumePeriods && points.size > 7 && i !in labelIndices) ||
                    (volumePeriods && with(density) { measurer.measure(label, axisStyle).size.width.toDp() } + 4.dp > valueWidth)) continue
                Text(label, Modifier.offset((xAt(i) - valueWidth / 2)
                    .coerceIn(0.dp, (width - valueWidth).coerceAtLeast(0.dp)), (yAt(p.value) - d.chartGap).coerceAtLeast(0.dp))
                    .width(valueWidth), color = ink, fontSize = d.axis, textAlign = TextAlign.Center, maxLines = 1)
            }
            if (selected in points.indices) {
                val p = points[selected]
                Column(Modifier.offset(
                    x = (xAt(selected) - d.measurementTipWidth / 2).coerceIn(0.dp, (width - d.measurementTipWidth).coerceAtLeast(0.dp)),
                    y = (yAt(p.value) - d.tooltipHeight).coerceAtLeast(0.dp))
                    .width(d.measurementTipWidth).background(tooltip, RoundedCornerShape(d.corner))
                    .padding(d.detailGap),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val through = p.through?.takeIf { it != p.date }
                    Text(if (through == null) p.date.statsDate(true) else "${p.date.statsDate(true)} ~ ${through.statsDate(through.year != p.date.year)}",
                        color = d.text, fontSize = d.axis, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    Text("${p.value.fmt()} $unit", color = ink, fontSize = d.body, fontWeight = FontWeight.Bold)
                    p.workouts?.let { Text("$it ${gymString(R.string.stats_count_workouts)}", color = d.text, fontSize = d.axis) }
                }
            }
        }
    }
}
