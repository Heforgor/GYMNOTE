package com.gymnote.app.training

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale

@Composable
internal fun WorkoutActionIcon(kind: String, ink: Color, modifier: Modifier, background: Color = Color.Transparent) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            fun polygon(vararg points: Pair<Int, Int>) = drawPath(Path().apply {
                moveTo(points[0].first.toFloat(), points[0].second.toFloat())
                for ((x, y) in points.drop(1)) lineTo(x.toFloat(), y.toFloat())
                close()
            }, ink)
            when (kind) {
                "delete" -> {
                    drawRoundRect(ink, Offset(6f, 8f), Size(12f, 13f), CornerRadius(2f))
                    drawRoundRect(ink, Offset(4f, 5f), Size(16f, 2f), CornerRadius(1f))
                    drawRoundRect(ink, Offset(9f, 3f), Size(6f, 3f), CornerRadius(1f))
                }
                "pin", "unpin" -> {
                    polygon(6 to 3, 18 to 3, 18 to 21, 12 to 17, 6 to 21)
                    if (kind == "unpin") drawLine(background, Offset(4f, 21f), Offset(20f, 3f), 3f, StrokeCap.Round)
                }
                "edit" -> polygon(3 to 21, 4 to 15, 16 to 3, 21 to 8, 9 to 20)
                "copy" -> {
                    drawRoundRect(ink, Offset(3f, 8f), Size(13f, 13f), CornerRadius(2f))
                    drawRoundRect(background, Offset(7f, 2f), Size(15f, 15f), CornerRadius(2f))
                    drawRoundRect(ink, Offset(9f, 3f), Size(12f, 12f), CornerRadius(2f))
                }
                "clock" -> {
                    drawCircle(ink, 8f, Offset(12f, 12f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
                    drawLine(ink, Offset(12f, 7f), Offset(12f, 12f), 2f, StrokeCap.Round)
                    drawLine(ink, Offset(12f, 12f), Offset(15f, 14f), 2f, StrokeCap.Round)
                }
                "dumbbell" -> {
                    drawLine(ink, Offset(3f, 12f), Offset(21f, 12f), 2f, StrokeCap.Round)
                    for (x in listOf(5f, 15f)) drawRoundRect(ink, Offset(x, 6f), Size(4f, 12f), CornerRadius(1f))
                }
                "flame" -> drawPath(Path().apply {
                    moveTo(12f, 2f)
                    cubicTo(14f, 8f, 21f, 10f, 20f, 15f)
                    cubicTo(20f, 25f, 4f, 25f, 4f, 15f)
                    cubicTo(4f, 11f, 7f, 9f, 8f, 7f)
                    cubicTo(8f, 11f, 11f, 9f, 12f, 2f)
                    close()
                }, ink)
                "flag" -> polygon(4 to 3, 21 to 3, 17 to 12, 7 to 12, 7 to 22, 4 to 22)
            }
        }
    }
}
