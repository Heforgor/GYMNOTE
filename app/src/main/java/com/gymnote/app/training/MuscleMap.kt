package com.gymnote.app.training

import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.ui.displayMuscles
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Original anterior/posterior schematic. Muscle groups are drawn individually for accessibility and tinting. */
@Composable fun MuscleMap(primary: Set<String>, secondary: Set<String>, modifier: Modifier = Modifier) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .43f)
    val accent = MaterialTheme.colorScheme.primary
    val labels = gymString(R.string.muscle_map_description, displayMuscles(primary.joinToString(", ")),
        displayMuscles(secondary.joinToString(", ")))
    Canvas(modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = labels }) {
        val scale = minOf(size.height / 115f, size.width / 146f)
        fun color(vararg terms: String): Color {
            fun matches(names: Set<String>) = names.any { name -> terms.any { name.contains(it, true) } }
            return when { matches(primary) -> accent; matches(secondary) -> accent.copy(alpha = .55f); else -> neutral }
        }
        for (front in listOf(true, false)) {
            val origin = size.width / 2 + (if (front) -33 else 33) * scale
            withTransform({ translate(origin, (size.height - 115 * scale) / 2); scale(scale, scale, Offset.Zero) }) {
                drawOval(neutral, Offset(-5f, 2f), Size(10f, 13f))
                drawLine(neutral, Offset(0f, 14f), Offset(0f, 19f), 6f)
                fun polygon(points: List<Pair<Int,Int>>, c: Color) {
                    val path = Path().apply { points.forEachIndexed { i, (x,y) -> if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat()) }; close() }
                    drawPath(path, c)
                }
                for (side in listOf(-1, 1)) {
                    fun part(c: Color, vararg xy: Pair<Int,Int>) = polygon(xy.map { (x, y) -> x * side to y }, c)
                    part(color("어깨","삼각"), 5 to 17,12 to 17,17 to 21,18 to 26,11 to 25,8 to 22)
                    part(if(front) color("가슴","흉근") else color("등","승모","광배"), 1 to 18,6 to 17,12 to 23,10 to 31,5 to 33,1 to 31)
                    part(color("복근","복부","코어","허리","척추","등"), 1 to 33,9 to 32,8 to 42,10 to 49,1 to 51)
                    part(if(front) color("이두","상완") else color("삼두","상완"), 12 to 26,18 to 27,22 to 39,17 to 42,13 to 34)
                    part(color("전완","아래팔"), 17 to 43,22 to 40,26 to 56,23 to 60,20 to 55)
                    part(if(front) color("고관절","내전","코어") else color("둔근","둔부","엉덩이"), 1 to 52,10 to 50,12 to 55,10 to 62,3 to 65,1 to 61)
                    part(if(front) color("대퇴사두","허벅지","하체","사두") else color("햄스트링","대퇴이두","하체"), 3 to 66,12 to 59,12 to 68,9 to 81,5 to 83)
                    part(color("종아리","비복","가자미"), 5 to 85,10 to 83,11 to 89,9 to 102,7 to 106,5 to 104)
                    part(neutral, 5 to 105,8 to 106,12 to 111,11 to 113,4 to 112)
                }
            }
        }
    }
}
