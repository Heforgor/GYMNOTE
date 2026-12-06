package com.gymnote.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val d = GymDesign
internal val LocalMenuRowIcon = staticCompositionLocalOf<String?> { null }

@Composable
internal fun MenuPage(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = d.menuInset, end = d.menuInset, top = d.menuTitleGap, bottom = d.menuGap),
        verticalArrangement = Arrangement.spacedBy(d.menuGap), content = content)
}

@Composable
internal fun MenuHeader(title: String, back: (() -> Unit)? = null, settings: (() -> Unit)? = null) {
    val ink = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = d.menuHeaderHeight).padding(end = d.menuInset),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(onClick = back, modifier = Modifier.size(d.menuTouch)) {
            val label = gymString(R.string.back).removePrefix("‹ ")
            MenuIcon("back", ink.onSurface, Modifier.size(d.menuChevron).semantics { contentDescription = label })
        } else Spacer(Modifier.width(d.menuInset))
        Text(title, Modifier.weight(1f), fontSize = d.menuTitle, fontWeight = FontWeight.Bold,
            lineHeight = d.menuTitle * 1.18f)
        if (settings != null) IconButton(onClick = settings, modifier = Modifier.size(d.menuTouch)) {
            val label = gymString(R.string.settings)
            MenuIcon("settings", ink.primary, Modifier.size(d.menuIcon).semantics { contentDescription = label })
        }
    }
}

@Composable
internal fun MenuCard(title: String? = null, icon: String = "settings", content: @Composable ColumnScope.() -> Unit) {
    val ink = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(d.menuTitleGap)) {
        if (title != null) Text(title, Modifier.padding(start = d.menuTitleGap), color = ink.onSurfaceVariant,
            fontSize = d.menuSection, fontWeight = FontWeight.SemiBold, lineHeight = d.menuSection * 1.16f)
        val surface = if (ink.background.luminance() < .3f) d.menuDarkCard else ink.surfaceContainer
        val shape = RoundedCornerShape(d.menuCorner)
        CompositionLocalProvider(LocalMenuRowIcon provides icon) {
            Column(Modifier.fillMaxWidth().clip(shape).background(surface), content = content)
        }
    }
}

@Composable
internal fun MenuAction(
    label: String,
    icon: String,
    value: String = "",
    detail: String = "",
    featured: Boolean = false,
    separator: Boolean = false,
    locked: Boolean = false,
    labelSuffix: String = "",
    rowInk: Color? = null,
    iconContent: (@Composable () -> Unit)? = null,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val ink = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()
        .then(if (onClick != null) Modifier.motionClick(onClick = onClick) else Modifier)
        .heightIn(min = if (featured) d.menuProfileHeight else d.menuRowHeight)
        .padding(horizontal = d.menuInset, vertical = d.menuTitleGap),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d.menuIconGap)) {
        if (featured) Box(
            Modifier.size(d.menuAvatar).background(
                if (ink.background.luminance() < .3f) d.menuAvatarBackground else ink.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            MenuIcon(icon, ink.primary, Modifier.size(d.menuIcon))
        } else if (iconContent != null) {
            Box(Modifier.size(d.menuIcon), contentAlignment = Alignment.Center) { iconContent() }
        } else MenuIcon(icon, rowInk ?: ink.onSurfaceVariant, Modifier.size(d.menuIcon))
        Column(Modifier.weight(1f)) {
            val size = if (featured) d.menuSection * 1.28f else d.menuLabel
            val labelColor = rowInk ?: if (locked) ink.onSurfaceVariant else ink.onSurface
            if (labelSuffix.isEmpty()) {
                Text(label, color = labelColor, fontSize = size,
                    fontWeight = FontWeight.SemiBold, lineHeight = size * 1.18f)
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(label, Modifier.weight(1f, fill = false), color = labelColor, fontSize = size,
                    fontWeight = FontWeight.SemiBold, lineHeight = size * 1.18f)
                Text(labelSuffix, color = ink.onSurfaceVariant, fontSize = d.menuDescription)
            }
            if (detail.isNotBlank()) Text(detail, color = ink.onSurfaceVariant, fontSize = d.menuDescription,
                lineHeight = d.menuDescription * 1.2f)
        }
        if (value.isNotBlank()) Text(value, Modifier.fillMaxWidth(.34f), color = ink.onSurfaceVariant,
            fontSize = d.menuDescription, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        if (locked) MenuIcon("lock", ink.onSurfaceVariant, Modifier.size(d.menuChevron))
        else if (onClick != null && showChevron) MenuIcon("next", ink.onSurfaceVariant, Modifier.size(d.menuChevron))
    }
    if (separator) MenuSeparator()
}

@Composable
internal fun MenuSwitch(label: String, icon: String, checked: Boolean, separator: Boolean = false,
    change: (Boolean) -> Unit) {
    val ink = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = d.menuRowHeight).toggleable(checked, role = Role.Switch,
        onValueChange = change).padding(horizontal = d.menuInset),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(d.menuIconGap)) {
        MenuIcon(icon, ink.onSurfaceVariant, Modifier.size(d.menuIcon))
        Text(label, Modifier.weight(1f), fontSize = d.menuLabel, fontWeight = FontWeight.SemiBold,
            lineHeight = d.menuLabel * 1.18f)
        Switch(checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedTrackColor = ink.primary, checkedThumbColor = ink.onPrimary))
    }
    if (separator) MenuSeparator()
}

@Composable
private fun MenuSeparator() {
    val ink = MaterialTheme.colorScheme
    HorizontalDivider(Modifier.padding(horizontal = d.menuInset),
        color = if (ink.background.luminance() < .3f) d.menuDivider else ink.outlineVariant)
}

@Composable
internal fun MenuIcon(name: String, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24
        val thickness = u * 1.85f
        fun p(x: Number, y: Number) = Offset(x.toFloat()*u, y.toFloat()*u)
        fun line(x: Number, y: Number, a: Number, b: Number) =
            drawLine(ink, p(x,y), p(a,b), thickness, StrokeCap.Round)
        fun circle(x: Number, y: Number, radius: Float) =
            drawCircle(ink, radius*u, p(x,y), style = Stroke(thickness))
        fun rect(x: Number, y: Number, w: Number, h: Number, radius: Float = 1.5f) =
            drawRoundRect(ink, p(x,y), Size(w.toFloat()*u,h.toFloat()*u), CornerRadius(radius*u), style = Stroke(thickness))
        fun path(points: List<Pair<Int, Int>>, close: Boolean = false) {
            val shape = Path()
            points.forEachIndexed { i, (x,y) ->
                if (i == 0) shape.moveTo(x*u,y*u) else shape.lineTo(x*u,y*u)
            }
            if (close) shape.close()
            drawPath(shape, ink, style = Stroke(thickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        when (name) {
            "back" -> path(listOf(14 to 5, 7 to 12, 14 to 19))
            "next" -> path(listOf(9 to 6, 15 to 12, 9 to 18))
            "settings" -> {
                val gear = Path()
                repeat(32) { i ->
                    val a = -PI/2 + 2*PI*i/32
                    val r = if (i%4 == 1 || i%4 == 2) 10.4f else 8.2f
                    val x = (12 + r*cos(a).toFloat())*u
                    val y = (12 + r*sin(a).toFloat())*u
                    if (i == 0) gear.moveTo(x,y) else gear.lineTo(x,y)
                }
                gear.close()
                drawPath(gear, ink, style = Stroke(thickness, join = StrokeJoin.Round))
                circle(12,12,3f)
            }
            "profile" -> {
                circle(12,8,3.4f)
                drawArc(ink, 185f, 170f, false, p(4,13), Size(16*u,13*u), style = Stroke(thickness, cap = StrokeCap.Round))
            }
            "dumbbell" -> {
                line(3,9,3,15); line(7,7,7,17); line(7,12,17,12)
                line(17,7,17,17); line(21,9,21,15)
            }
            "note", "calculator", "gym" -> {
                rect(5,2,14,20)
                if (name == "note") for (y in listOf(7,12,17)) line(8,y,16,y)
                else {
                    if (name == "calculator") line(8,7,16,7)
                    val marks = if (name == "calculator") listOf(12,16) else listOf(7,12,17)
                    marks.forEach { y -> for (x in listOf(9,15)) drawCircle(ink, u, p(x,y)) }
                }
            }
            "goal", "plate" -> {
                circle(12,12,9f); circle(12,12,if (name == "goal") 5.6f else 1.7f)
                if (name == "goal") drawCircle(ink, 2*u, p(12,12))
            }
            "fire" -> path(listOf(12 to 2, 14 to 8, 17 to 12, 18 to 7, 21 to 14, 19 to 20,
                13 to 22, 6 to 20, 3 to 15, 7 to 8, 8 to 13), true)
            "pie" -> {
                circle(12,12,9f); line(12,3,12,12); line(12,12,21,12)
            }
            "cloud" -> {
                val cloud = Path().apply {
                    moveTo(6*u,19*u); cubicTo(0f,19*u,0f,10*u,7*u,10*u)
                    cubicTo(8*u,2*u,18*u,3*u,18*u,11*u)
                    cubicTo(24*u,10*u,24*u,19*u,19*u,19*u); close()
                }
                drawPath(cloud, ink, style = Stroke(thickness, join = StrokeJoin.Round))
            }
            "lock" -> {
                rect(5,10,14,11)
                drawArc(ink, 180f, 180f, false, p(8,4), Size(8*u,10*u), style = Stroke(thickness))
                line(8,9,8,10); line(16,9,16,10); line(12,14,12,17)
            }
            "trash" -> {
                line(3,6,21,6); line(9,3,15,3)
                path(listOf(5 to 7, 7 to 21, 17 to 21, 19 to 7))
                line(10,10,10,17); line(14,10,14,17)
            }
            "info", "time" -> {
                circle(12,12,9f)
                if (name == "info") { drawCircle(ink,u,p(12,7)); line(12,11,12,17) }
                else { line(12,6,12,12); line(12,12,16,15) }
            }
            "upload", "download" -> {
                path(listOf(3 to 15, 3 to 21, 21 to 21, 21 to 15))
                line(12,3,12,16)
                if (name == "upload") path(listOf(7 to 8, 12 to 3, 17 to 8))
                else path(listOf(7 to 11, 12 to 16, 17 to 11))
            }
            "chart" -> {
                path(listOf(3 to 4, 3 to 21, 22 to 21))
                path(listOf(7 to 16, 11 to 11, 15 to 14, 21 to 7))
            }
            "list" -> {
                for (y in listOf(6, 12, 18)) {
                    drawCircle(ink, u, p(4,y))
                    line(8,y,21,y)
                }
            }
            "grid" -> {
                rect(3,3,18,18)
                line(12,3,12,21); line(3,12,21,12)
            }
            "trophy" -> {
                path(listOf(7 to 3, 17 to 3, 17 to 10, 15 to 14, 12 to 16, 9 to 14, 7 to 10), true)
                path(listOf(7 to 5, 3 to 5, 3 to 9, 5 to 12, 8 to 12))
                path(listOf(17 to 5, 21 to 5, 21 to 9, 19 to 12, 16 to 12))
                line(12,16,12,21); line(8,21,16,21)
            }
            "globe" -> {
                circle(12,12,9f)
                drawOval(ink, p(8,3), Size(8*u,18*u), style = Stroke(thickness))
                line(3,12,21,12)
            }
            "scale" -> {
                rect(3,3,18,18,3f)
                drawArc(ink, 180f, 180f, false, p(7,7), Size(10*u,8*u), style = Stroke(thickness))
                line(12,12,14,9)
            }
            "phone", "vibration" -> {
                rect(7,3,10,18,2f)
                line(11,18,13,18)
                if (name == "vibration") {
                    path(listOf(4 to 6, 2 to 10, 4 to 14, 2 to 18))
                    path(listOf(20 to 6, 22 to 10, 20 to 14, 22 to 18))
                }
            }
            "calendar" -> {
                rect(3,5,18,16); line(3,10,21,10); line(8,3,8,7); line(16,3,16,7)
            }
            "folder" -> path(listOf(2 to 6, 8 to 6, 11 to 9, 22 to 9, 22 to 20, 2 to 20), true)
            "shield" -> {
                path(listOf(12 to 2, 21 to 6, 20 to 15, 12 to 22, 4 to 15, 3 to 6), true)
                path(listOf(8 to 12, 11 to 15, 16 to 9))
            }
            "bell" -> {
                path(listOf(4 to 18, 6 to 13, 6 to 8, 9 to 4, 15 to 4, 18 to 8, 18 to 13, 20 to 18), true)
                line(10,21,14,21)
            }
            else -> { line(4,6,20,6); line(4,12,20,12); line(4,18,20,18); for ((x,y) in listOf(8 to 6,15 to 12,10 to 18)) drawCircle(ink, 2*u,p(x,y)) }
        }
    }
}
