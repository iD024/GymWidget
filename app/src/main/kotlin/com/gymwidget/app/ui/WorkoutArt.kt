package com.gymwidget.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import com.gymwidget.app.ui.theme.GymColors

/** Layered plates and a knurled grip, drawn in a 160-unit square. */
@Composable
internal fun WorkoutArt(modifier: Modifier) {
    Canvas(modifier) {
        val ink = GymColors.Canvas
        val steel = Color(0xFF535D60)
        scale(size.minDimension / 160f, pivot = Offset.Zero) {
            val pivot = Offset(80f, 80f)
            for (r in 48..150 step 12) {
                drawCircle(ink.copy(alpha = .12f), r.toFloat(), pivot, style = Stroke(.9f))
            }
            rotate(-36f, pivot) {
                val rubber = Brush.verticalGradient(
                    listOf(ink, steel, Color(0xFF242A2B), ink, Color(0xFF373C3E)), 38f, 122f,
                )
                fun plate(x: Float, radius: Float, thickness: Int) {
                    val width = radius * .46f
                    val bounds = Size(width * 2, radius * 2)
                    val edge = Offset(x - width, 80 - radius)
                    for (i in thickness downTo 0) {
                        drawOval(rubber, edge + Offset(i.toFloat(), 0f), bounds)
                    }
                    drawOval(ink, edge, bounds)
                    drawOval(steel, edge, bounds, style = Stroke(1.2f))
                    drawOval(steel, edge + Offset(3f, 6f), Size(width * 2 - 6f, radius * 2 - 12f), style = Stroke(1f))
                }
                plate(142f, 26f, 8)
                plate(129f, 36f, 12)
                plate(115f, 42f, 12)
                drawRect(Brush.verticalGradient(listOf(ink, steel, Color.White, steel, ink), 72f, 88f),
                    Offset(38f, 72f), Size(78f, 16f))
                for (x in 52..105 step 3) {
                    drawLine(ink.copy(alpha = .55f), Offset(x.toFloat(), 72f), Offset(x - 5f, 88f), 1f)
                }
                plate(33f, 42f, 12)
                plate(20f, 36f, 12)
                plate(10f, 26f, 9)
                drawOval(steel, Offset(3f, 68f), Size(12f, 24f))
                drawOval(ink, Offset(4f, 71f), Size(8f, 18f))
            }
        }
    }
}
