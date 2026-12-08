package com.gymnote.app.metrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val d = StatsDesign

private data class Plot(val width: Dp, val height: Dp, val left: Dp, val right: Dp = d.plotInset) {
    val drawableWidth get() = (width - left - right).coerceAtLeast(Dp.Hairline)
    val baseline get() = height - d.axisFooter
    private val drawableHeight get() = (baseline - d.chartTop).coerceAtLeast(Dp.Hairline)

    fun x(index: Int, count: Int, bands: Boolean): Dp =
        left + if (bands) drawableWidth * ((index + .5f) / count) else drawableWidth * (index.toFloat() / (count - 1).coerceAtLeast(1))

    fun y(value: Double, ceiling: Double): Dp = baseline - drawableHeight * (value / ceiling).toFloat().coerceIn(0f, 1f)
}

@Composable
private fun StatsPlot(
    ratio: Float, left: Dp = d.plotInset, wide: Boolean = false, content: @Composable BoxScope.(Plot) -> Unit,
) {
    val room = if (wide) d.trendOutset else 0.dp
    val modifier = if (wide) Modifier.layout { measurable, constraints ->
        val extra = room.roundToPx()
        val chart = measurable.measure(constraints.offset(horizontal = extra * 2))
        layout(chart.width - extra * 2, chart.height) { chart.placeRelative(-extra, 0) }
    } else Modifier
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val height = ((this.maxWidth - room * 2) * ratio).coerceIn(d.minChart, d.maxChart) + d.axisFooter
        val plot = if (wide) Plot(maxWidth, height, d.trendInset, d.trendInset) else Plot(maxWidth, height, left)
        Box(Modifier.fillMaxWidth().height(height)) { content(plot) }
    }
}

private fun Modifier.chartTouch(
    count: Int, left: Dp, right: Dp, bands: Boolean, drag: Boolean,
    onSelect: (Int) -> Unit,
): Modifier = chartScrub(left, right, drag) { fraction ->
    val index = if (bands) (fraction * count).toInt() else (fraction * (count - 1)).roundToInt()
    onSelect(index.coerceIn(0, count - 1))
}

internal fun Modifier.chartScrub(
    left: Dp, right: Dp, drag: Boolean, onFraction: (Float) -> Unit,
): Modifier {
    fun fraction(x: Float, width: Float, start: Float, end: Float) =
        ((x - start) / (width - start - end).coerceAtLeast(1f)).coerceIn(0f, 1f)
    val taps = pointerInput(left, right, onFraction) {
        detectTapGestures { onFraction(fraction(it.x, size.width.toFloat(), left.toPx(), right.toPx())) }
    }
    return if (!drag) taps else taps.pointerInput(left, right, onFraction) {
        detectHorizontalDragGestures(onDragStart = {
            onFraction(fraction(it.x, size.width.toFloat(), left.toPx(), right.toPx()))
        }) { change, _ -> onFraction(fraction(change.position.x, size.width.toFloat(), left.toPx(), right.toPx())) }
    }
}

@Composable
private fun PlotTick(label: String, centerX: Dp, top: Dp, width: Dp, color: Color = d.text, font: TextUnit = d.axis) {
    Text(label, Modifier.offset(x = centerX - width / 2, y = top).width(width),
        fontSize = font, lineHeight = font * 1.15f, color = color,
        fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, softWrap = false)
}

@Composable
internal fun ChangePlot(values: List<MuscleVolumeComparison>, labels: List<String>, weekly: Boolean, formatK: (Double) -> String) {
    val tops = values.map { if (weekly) it.weeklyBarTop else abs(it.change) }
    val maxValue = tops.maxOrNull() ?: 0.0
    val magnitude = if (maxValue > 0.0) 10.0.pow(floor(log10(maxValue / 4))) else 1000.0
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= maxValue / 4 } * magnitude
    val levels = if (maxValue == 0.0) 3 else ceil(maxValue / step).toInt().coerceAtLeast(1)
    val ceiling = levels * step
    StatsPlot(d.barsRatio, left = d.barsAxis) { plot ->
        val heights = tops.map { animateFloatAsState((it / ceiling).toFloat(), tween(GymMotion.graph), label = "Muscle volume") }
        val actual = if (weekly) values.map {
            animateFloatAsState((it.current / ceiling).toFloat(), tween(GymMotion.graph), label = "Current volume")
        } else emptyList()
        val colors = values.map { animateColorAsState(if (it.change >= 0.0) d.green else d.red, tween(GymMotion.graph), label = "Muscle change") }
        Canvas(Modifier.matchParentSize()) {
            heights.forEachIndexed { index, height ->
                val top = height.value.toDouble()
                if (weekly) {
                    val current = actual[index].value.toDouble().coerceIn(0.0, top)
                    val split = plot.y(current, 1.0).toPx()
                    clipRect(bottom = split) { bar(plot, index, values.size, top, 1.0, d.deltaBar, d.red) }
                    clipRect(top = split) { bar(plot, index, values.size, top, 1.0, d.deltaBar, d.green) }
                } else bar(plot, index, values.size, top, 1.0, d.deltaBar, colors[index].value)
            }
        }
        for (tick in 0..levels) {
            val label = formatK(tick * step).replace(".0k", "k")
            PlotTick(label, d.barsAxis / 2, plot.y(tick * step, ceiling) - d.contentGap, d.barsAxis, font = d.axisTick)
        }
        val band = plot.drawableWidth / values.size
        values.forEachIndexed { index, value ->
            val x = plot.x(index, values.size, true)
            val change = value.change
            val label = (if (weekly && change > 0) "+" else "") + formatK(change)
            PlotTick(label, x, plot.y(tops[index], ceiling) - d.chartTop, band,
                if (change < 0) d.red else d.green, font = d.axisTick)
            PlotTick(labels[index], x, plot.baseline + d.contentGap, band)
        }
    }
}

@Composable
internal fun MuscleSetPlot(values: List<Double>, labels: List<String>, format: @Composable (Double) -> String) {
    val highest = values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
    val shape = RoundedCornerShape(7.dp)
    val quantities = values.map { format(it) }
    val textStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(
        fontSize = (d.body.value + 1).sp, fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun columnWidth(text: List<String>): Dp = with(density) {
        text.maxOf { measurer.measure(it, style = textStyle, maxLines = 1).size.width }.toDp()
    }
    val labelWidth = columnWidth(labels)
    val quantityWidth = columnWidth(quantities)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        values.forEachIndexed { index, value ->
            val fraction by animateFloatAsState((value / highest).toFloat(), tween(GymMotion.graph), label = "Muscle sets")
            Row(Modifier.fillMaxWidth().heightIn(min = 29.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(labels[index], Modifier.width(labelWidth), color = d.text, style = textStyle, maxLines = 1)
                Box(Modifier.weight(1f).height(21.dp).clip(shape).background(Color(0xFF2D2D2D))) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(shape).background(d.lime))
                }
                Text(quantities[index], Modifier.width(quantityWidth), color = d.text, style = textStyle,
                    textAlign = TextAlign.End, maxLines = 1)
            }
        }
    }
}

private fun DrawScope.bar(plot: Plot, index: Int, count: Int, value: Double, ceiling: Double, width: Dp, color: Color) {
    if (value <= 0.0) return
    val w = width.coerceAtMost(plot.drawableWidth / count * .6f).toPx()
    val y = plot.y(value, ceiling).toPx()
    val h = plot.baseline.toPx() - y
    drawRoundRect(color, Offset(plot.x(index, count, true).toPx() - w / 2, y), Size(w, h),
        CornerRadius(minOf(3.5.dp.toPx(), w * .25f, h * .25f)))
}

private fun Plot.curve(draw: DrawScope, points: List<Double>, ceiling: Double): Path = with(draw) {
    val path = Path()
    val zero = baseline.toPx()
    val startX = left.toPx()
    val riseX = (startX + x(0, 7, true).toPx()) / 2f
    path.moveTo(startX, zero)
    path.lineTo(riseX, zero)
    points.forEachIndexed { i, value ->
        val x = x(i, 7, true).toPx()
        val y = y(value, ceiling).toPx()
        val lastX = if (i == 0) riseX else x(i - 1, 7, true).toPx()
        val lastY = if (i == 0) zero else y(points[i - 1], ceiling).toPx()
        // 제어점의 y는 끝점과 같아서 누적값이 감소하거나 양 끝값을 넘어가지 않는다.
        val middle = (lastX + x) / 2
        path.cubicTo(middle, lastY, middle, y, x, y)
    }
    path
}

private fun Modifier.weeklyTouch(left: Dp, right: Dp, select: (Int) -> Unit): Modifier =
    pointerInput(left, right, select) {
        val width = (size.width - left.toPx() - right.toPx()).coerceAtLeast(1f)
        fun selectAt(x: Float) = select((((x - left.toPx()) / width) * 7).toInt().coerceIn(0, 6))
        awaitEachGesture {
            val down = awaitFirstDown()
            selectAt(down.position.x)
            var scrubbing = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed) break
                    val travel = change.position - down.position
                    if (!scrubbing) {
                        val horizontal = abs(travel.x)
                        val vertical = abs(travel.y)
                        if (vertical >= viewConfiguration.touchSlop && vertical >= horizontal) break
                        scrubbing = horizontal >= viewConfiguration.touchSlop
                    }
                    if (scrubbing) {
                        change.consume()
                        selectAt(change.position.x)
                    } else if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed }) {
                        break
                    }
                }
            } finally {
                select(-1)
            }
        }
    }

@Composable
internal fun WeeklyPlot(data: WeeklyGrowth, labels: List<String>, quantity: (Double) -> String) {
    var selected by remember(data.current, data.previous) { mutableIntStateOf(-1) }
    val select by rememberUpdatedState<(Int) -> Unit> { selected = it }
    val onSelect = remember { { index: Int -> select(index) } }
    val ceiling = maxOf(1.0, data.current.lastOrNull() ?: 0.0, data.previous.lastOrNull() ?: 0.0) * 1.06
    val currentValue = data.current.getOrNull(selected)
    val previousValue = data.previous.getOrNull(selected)
    StatsPlot(d.chartRatio, wide = true) { plot ->
        Canvas(Modifier.matchParentSize().weeklyTouch(plot.left, plot.right, onSelect)) {
            val seriesToDraw = listOf(data.previous to d.previousWeekOrange) +
                listOfNotNull((data.current to d.lime).takeIf { data.currentRecordedDays.isNotEmpty() })
            seriesToDraw.forEach { (series, color) ->
                if (series.isNotEmpty()) {
                    drawPath(plot.curve(this, series, ceiling), color, style = Stroke(d.lineWidth.toPx(), cap = StrokeCap.Round))
                }
            }
            if (previousValue != null) {
                val x = plot.x(selected, 7, true).toPx()
                val actual = currentValue?.let { plot.y(it, ceiling).toPx() }
                val prior = plot.y(previousValue, ceiling).toPx()
                val baseline = plot.baseline.toPx()
                drawLine(d.previousWeekOrange, Offset(x, prior), Offset(x, baseline), d.lineWidth.toPx() * 1.2f)
                if (actual != null) drawLine(d.lime, Offset(x, actual), Offset(x, baseline), d.lineWidth.toPx() * .8f)
                drawCircle(d.previousWeekOrange, d.point.toPx() * 1.65f, Offset(x, prior))
                if (actual != null) drawCircle(d.lime, d.point.toPx() * 1.3f, Offset(x, actual))
            }
        }
        labels.forEachIndexed { index, label ->
            val slot = plot.drawableWidth / 7
            val center = plot.x(index, 7, true)
            PlotTick(label, center, plot.baseline + d.contentGap, slot)
        }
        if (previousValue != null) {
            val x = plot.x(selected, 7, true)
            val y = plot.y(maxOf(currentValue ?: 0.0, previousValue), ceiling)
            Box(Modifier.align(Alignment.TopStart)) {
                ChartTooltip(plot, x, y, listOf((currentValue?.let(quantity) ?: "—") to d.lime, quantity(previousValue) to d.orange))
            }
        }
    }
}

@Composable
internal fun PeriodPlot(
    periods: List<StatsPeriod>, labels: List<String>, formatNumber: (Double) -> String, quantity: (Double) -> String,
) {
    var selected by remember(periods) { mutableIntStateOf(-1) }
    val select = remember(periods) { { index: Int -> selected = if (index == selected) -1 else index } }
    val average = periods.map { it.value }.average()
    val ceiling = (periods.maxOfOrNull { it.value } ?: 0.0).coerceAtLeast(1.0) * 1.06
    StatsPlot(d.periodRatio, wide = true) { plot ->
        val heights = periods.map { animateFloatAsState((it.value / ceiling).toFloat(), tween(GymMotion.graph), label = "Period volume") }
        val averageFraction by animateFloatAsState((average / ceiling).toFloat(), tween(GymMotion.graph), label = "Average volume")
        val averageY = plot.y(averageFraction.toDouble(), 1.0)
        Canvas(Modifier.matchParentSize().chartTouch(periods.size, plot.left, plot.right, true, false, select)) {
            heights.forEachIndexed { index, height ->
                bar(plot, index, periods.size, height.value.toDouble(), 1.0, d.trendBar, d.orange)
            }
            drawLine(d.red, Offset(0f, averageY.toPx()), Offset(size.width, averageY.toPx()),
                strokeWidth = d.lineWidth.toPx() / 2,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(d.dash.toPx(), d.dash.toPx() / 2)))
        }
        val slot = plot.drawableWidth / periods.size
        labels.forEachIndexed { index, label ->
            PlotTick(label, plot.x(index, periods.size, true), plot.baseline + d.contentGap, slot,
                font = if (slot < d.compactAxisSlot) d.compactAxis else d.axis)
        }
        if (selected in periods.indices) {
            ChartTooltip(plot, plot.x(selected, periods.size, true), plot.y(periods[selected].value, ceiling),
                listOf(quantity(periods[selected].value) to d.orange))
        }
        Text(formatNumber(average), Modifier.align(Alignment.TopCenter).offset(y = averageY - d.contentGap)
            .background(d.background, RoundedCornerShape(d.corner)).padding(horizontal = d.contentGap / 2),
            color = d.text, fontWeight = FontWeight.Bold, fontSize = d.axis)
    }
}

@Composable
private fun ChartTooltip(plot: Plot, x: Dp, y: Dp, lines: List<Pair<String, Color>>) {
    val maxX = (plot.width - d.tooltipWidth).coerceAtLeast(Dp.Hairline)
    val height = if (lines.size > 1) d.tooltipHeight else d.tooltipHeight / 2
    Column(Modifier.offset(x = (x - d.tooltipWidth / 2).coerceIn(Dp.Hairline, maxX),
        y = (y - height - d.contentGap).coerceAtLeast(Dp.Hairline))
        .width(d.tooltipWidth).heightIn(min = height)
        .background(d.tooltip, RoundedCornerShape(d.corner)).padding(horizontal = d.contentGap / 2),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        lines.forEach { (label, ink) ->
            Text(label, color = ink, fontSize = d.tooltipText, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun RadarPlot(series: List<List<Double>>, colors: List<Color>, labels: List<String>, description: String) {
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = description }) {
        val height = (this.maxWidth * d.radarRatio).coerceIn(d.minChart, d.maxChart)
        val width = maxWidth
        val radius = minOf(width, height) * .34f
        val labelBand = width / 4
        Box(Modifier.fillMaxWidth().height(height)) {
            Canvas(Modifier.matchParentSize()) {
                fun point(i: Int, fraction: Double): Offset {
                    val angle = -PI / 2 + i * PI / 3
                    return center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (radius.toPx() * fraction.toFloat())
                }
                fun polygon(values: List<Double>): Path = Path().apply {
                    values.forEachIndexed { i, v ->
                        val p = point(i, v)
                        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                    close()
                }
                drawPath(polygon(List(6) { 1.0 }), d.divider, style = Stroke(d.lineWidth.toPx() / 2))
                repeat(6) { i -> drawLine(d.divider, center, point(i, 1.0), d.lineWidth.toPx() / 2) }
                series.zip(colors).forEach { (values, ink) ->
                    val largest = values.maxOrNull() ?: 0.0
                    if (largest > 0.0) {
                        val ratios = values.map { it / largest }
                        val shape = polygon(ratios)
                        drawPath(shape, ink.copy(alpha = .18f))
                        drawPath(shape, ink, style = Stroke(d.lineWidth.toPx() / 1.5f))
                        ratios.forEachIndexed { i, v -> if (v > 0.0) drawCircle(ink, d.point.toPx() / 2, point(i, v)) }
                    }
                }
            }
            labels.forEachIndexed { index, label ->
                val angle = -PI / 2 + index * PI / 3
                val x = (width / 2 + (radius + d.chartGap) * cos(angle).toFloat())
                    .coerceIn(labelBand / 2, width - labelBand / 2)
                val y = (height / 2 + (radius + d.chartGap) * sin(angle).toFloat() - d.contentGap)
                    .coerceIn(Dp.Hairline, height - d.chartTop)
                PlotTick(label, x, y, labelBand)
            }
        }
    }
}
