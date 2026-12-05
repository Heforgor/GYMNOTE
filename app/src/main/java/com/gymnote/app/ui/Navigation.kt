package com.gymnote.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymnote.app.R

private val tabNames = listOf(R.string.home, R.string.history, R.string.statistics, R.string.menu)

internal val GymHomeBackground = Color(0xFF101010)
internal val GymHomeAccent = Color(0xFFA3FF12)
internal val GymHomeSecondary = Color(0xFFACACAC)

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val home = selected == 0
    Column(Modifier.fillMaxWidth().background(if (home) GymHomeBackground else colors.surface)) {
        HorizontalDivider(color = if (home) Color(0xFF2B2B2B) else colors.outlineVariant)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            tabNames.forEachIndexed { index, resource ->
                val active = index == selected
                val targetInk = if (home) {
                    if (active) GymHomeAccent else GymHomeSecondary
                } else {
                    if (active) colors.primary else colors.onSurfaceVariant
                }
                val ink by animateColorAsState(targetInk, tween(GymMotion.tab), label = "Tab color")
                Column(
                    Modifier.weight(1f).heightIn(min = 72.dp).testTag("tab-$index")
                        .selectable(active, role = Role.Tab) { onSelect(index) }
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    TabIcon(index, active, ink)
                    Text(gymString(resource), color = ink, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TabIcon(index: Int, active: Boolean, ink: Color) {
    Canvas(Modifier.size(25.dp)) {
        val unit = size.width / 24
        val stroke = Stroke(2.1f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x: Float, y: Float, endX: Float, endY: Float) {
            drawLine(ink, Offset(x * unit, y * unit), Offset(endX * unit, endY * unit),
                stroke.width, cap = StrokeCap.Round)
        }
        when (index) {
            0 -> {
                val roof = Path().apply {
                    moveTo(1.5f * unit, 11 * unit)
                    lineTo(12 * unit, 2 * unit)
                    lineTo(22.5f * unit, 11 * unit)
                    lineTo(20.3f * unit, 11 * unit)
                    lineTo(20.3f * unit, 22 * unit)
                    lineTo(14.5f * unit, 22 * unit)
                    lineTo(14.5f * unit, 16 * unit)
                    quadraticTo(14.5f * unit, 15 * unit, 13.5f * unit, 15 * unit)
                    lineTo(10.5f * unit, 15 * unit)
                    quadraticTo(9.5f * unit, 15 * unit, 9.5f * unit, 16 * unit)
                    lineTo(9.5f * unit, 22 * unit)
                    lineTo(3.7f * unit, 22 * unit)
                    lineTo(3.7f * unit, 11 * unit)
                    close()
                }
                drawPath(roof, ink, style = if (active) Fill else stroke)
            }
            1 -> {
                drawRoundRect(ink, Offset(3 * unit, 5 * unit), Size(18 * unit, 17 * unit),
                    CornerRadius(1.4f * unit), style = stroke)
                line(3f, 9f, 21f, 9f)
                line(8f, 2.5f, 8f, 6f)
                line(16f, 2.5f, 16f, 6f)
            }
            2 -> {
                listOf(10, 2, 5).forEachIndexed { bar, top ->
                    drawRoundRect(ink, Offset((2 + bar * 7.5f) * unit, top * unit),
                        Size(5.25f * unit, (22 - top) * unit), CornerRadius(1.6f * unit))
                }
            }
            else -> for (y in listOf(5f, 12f, 19f)) line(3f, y, 21f, y)
        }
    }
}
