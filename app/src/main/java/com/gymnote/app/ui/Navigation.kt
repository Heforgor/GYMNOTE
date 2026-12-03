package com.gymnote.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

val tabNames = listOf("홈", "기록", "통계", "신체", "메뉴")
val englishTabs = listOf("Home", "History", "Stats", "Body", "Menu")

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        tabNames.forEachIndexed { index, ko ->
            val on = index == selected
            val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            val label = if (LocalOptions.current["language"] == "en") englishTabs[index] else ko
            Column(Modifier.weight(1f).heightIn(min=56.dp).testTag("tab-$index").selectable(on, role=Role.Tab) { onSelect(index) },
                horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
                Canvas(Modifier.size(20.dp)) {
                    val u = size.width / 24
                    val stroke = Stroke(1.9f * u)
                    fun line(x: Int, y: Int, a: Int, b: Int) = drawLine(color, Offset(x*u,y*u),Offset(a*u,b*u),stroke.width)
                    when(index) {
                        0 -> { val p=Path().apply { moveTo(2*u,11*u);lineTo(12*u,3*u);lineTo(22*u,11*u);lineTo(20*u,11*u);lineTo(20*u,21*u);lineTo(14*u,21*u);lineTo(14*u,14*u);lineTo(10*u,14*u);lineTo(10*u,21*u);lineTo(4*u,21*u);lineTo(4*u,11*u);close() }; drawPath(p,color,style=stroke) }
                        1 -> { drawRect(color,Offset(3*u,5*u),Size(18*u,16*u),style=stroke);line(3,10,21,10);line(8,2,8,7);line(16,2,16,7) }
                        2 -> { listOf(9,3,6).forEachIndexed { i, y-> drawRect(color,Offset((3+i*7)*u,y*u),Size(4*u,(21-y)*u)) } }
                        3 -> { drawCircle(color,4*u,Offset(12*u,7*u),style=stroke);drawArc(color,180f,180f,false,Offset(4*u,13*u),Size(16*u,14*u),style=stroke) }
                        else -> for (y in listOf(5,12,19)) line(3,y,21,y)
                    }
                }
                Text(label, color=color, style=MaterialTheme.typography.labelSmall)
            }
        }
    }
}
