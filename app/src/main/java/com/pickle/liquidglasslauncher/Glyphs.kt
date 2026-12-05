package com.pickle.liquidglasslauncher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Hand drawn line glyphs so the whole UI keeps one thin, iOS-ish stroke weight. */
enum class Glyph {
    Search, Sliders, Wifi, Bluetooth, Flash, Rotate, Airplane, Settings,
    Wallpaper, Home, Plus, Close, Check, Grid, Sun, Volume, Battery,
    Chip, ChevronDown, ChevronRight, More, Minus, Pencil, Trash, Sparkle, Moon
}

@Composable
fun GlyphView(
    glyph: Glyph,
    size: Dp = 20.dp,
    color: Color = LG.Text,
    stroke: Dp = 1.7.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        drawGlyph(glyph, color, stroke.toPx(), this.size.minDimension)
    }
}

private fun DrawScope.drawGlyph(glyph: Glyph, color: Color, swRaw: Float, box: Float) {
    val u = box / 24f
    val sw = swRaw.coerceAtLeast(1f)
    val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun o(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
        drawLine(color, o(x1, y1), o(x2, y2), strokeWidth = sw, cap = StrokeCap.Round)
    }
    fun poly(vararg pts: Float, close: Boolean = false) {
        val p = Path()
        var i = 0
        while (i + 1 < pts.size) {
            if (i == 0) p.moveTo(pts[i] * u, pts[i + 1] * u) else p.lineTo(pts[i] * u, pts[i + 1] * u)
            i += 2
        }
        if (close) p.close()
        drawPath(p, color, style = stroke)
    }

    when (glyph) {
        Glyph.Search -> {
            drawCircle(color, radius = 6.4f * u, center = o(10.6f, 10.6f), style = stroke)
            line(15.4f, 15.4f, 20.6f, 20.6f)
        }
        Glyph.Sliders -> {
            line(3f, 7f, 21f, 7f); line(3f, 12f, 21f, 12f); line(3f, 17f, 21f, 17f)
            drawCircle(color, radius = 2.2f * u, center = o(8f, 7f))
            drawCircle(color, radius = 2.2f * u, center = o(15.5f, 12f))
            drawCircle(color, radius = 2.2f * u, center = o(9.5f, 17f))
        }
        Glyph.Wifi -> {
            for (r in floatArrayOf(4.6f, 8.8f, 13f)) {
                drawArc(
                    color = color,
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = o(12f - r, 17.6f - r),
                    size = Size(2 * r * u, 2 * r * u),
                    style = stroke
                )
            }
            drawCircle(color, radius = 1.5f * u, center = o(12f, 17.6f))
        }
        Glyph.Bluetooth -> {
            line(12f, 2.6f, 12f, 21.4f)
            poly(12f, 2.6f, 17.6f, 7.4f, 6.4f, 16.6f)
            poly(6.4f, 7.4f, 17.6f, 16.6f, 12f, 21.4f)
        }
        Glyph.Flash -> {
            val p = Path().apply {
                moveTo(13.6f * u, 2f * u)
                lineTo(5f * u, 13.6f * u)
                lineTo(10.4f * u, 13.6f * u)
                lineTo(9.4f * u, 22f * u)
                lineTo(19f * u, 10.2f * u)
                lineTo(12.6f * u, 10.2f * u)
                close()
            }
            drawPath(p, color)
        }
        Glyph.Rotate -> {
            drawArc(
                color = color,
                startAngle = -55f,
                sweepAngle = 285f,
                useCenter = false,
                topLeft = o(3.4f, 3.4f),
                size = Size(17.2f * u, 17.2f * u),
                style = stroke
            )
            val p = Path().apply {
                moveTo(18.6f * u, 3.4f * u)
                lineTo(18.6f * u, 9.2f * u)
                lineTo(12.9f * u, 8.2f * u)
            }
            drawPath(p, color, style = stroke)
        }
        Glyph.Airplane -> {
            val p = Path().apply {
                moveTo(12f * u, 1.8f * u)
                lineTo(13.4f * u, 8.6f * u)
                lineTo(21.4f * u, 12.4f * u)
                lineTo(21.4f * u, 14.6f * u)
                lineTo(13.4f * u, 13f * u)
                lineTo(12.9f * u, 18.6f * u)
                lineTo(15.8f * u, 20.8f * u)
                lineTo(15.8f * u, 22.2f * u)
                lineTo(12f * u, 21.1f * u)
                lineTo(8.2f * u, 22.2f * u)
                lineTo(8.2f * u, 20.8f * u)
                lineTo(11.1f * u, 18.6f * u)
                lineTo(10.6f * u, 13f * u)
                lineTo(2.6f * u, 14.6f * u)
                lineTo(2.6f * u, 12.4f * u)
                lineTo(10.6f * u, 8.6f * u)
                close()
            }
            drawPath(p, color)
        }
        Glyph.Settings -> {
            drawCircle(color, radius = 6.4f * u, center = o(12f, 12f), style = stroke)
            drawCircle(color, radius = 2.1f * u, center = o(12f, 12f))
            for (i in 0 until 8) {
                val a = Math.toRadians((i * 45).toDouble())
                val c = Math.cos(a).toFloat()
                val s = Math.sin(a).toFloat()
                line(12f + c * 7.6f, 12f + s * 7.6f, 12f + c * 10.1f, 12f + s * 10.1f)
            }
        }
        Glyph.Wallpaper -> {
            drawRoundRect(
                color = color,
                topLeft = o(3.4f, 5f),
                size = Size(17.2f * u, 14f * u),
                cornerRadius = CornerRadius(3f * u),
                style = stroke
            )
            drawCircle(color, radius = 1.7f * u, center = o(8.2f, 10.2f))
            poly(4.8f, 17.6f, 9.6f, 12.4f, 13.2f, 16.2f, 16.2f, 13.2f, 20.2f, 17.8f)
        }
        Glyph.Home -> {
            poly(3f, 11.6f, 12f, 3.4f, 21f, 11.6f)
            poly(5.6f, 10.8f, 5.6f, 20.6f, 9.8f, 20.6f, 9.8f, 14.4f, 14.2f, 14.4f, 14.2f, 20.6f, 18.4f, 20.6f, 18.4f, 10.8f)
        }
        Glyph.Plus -> { line(12f, 4.5f, 12f, 19.5f); line(4.5f, 12f, 19.5f, 12f) }
        Glyph.Minus -> line(5f, 12f, 19f, 12f)
        Glyph.Close -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Glyph.Check -> poly(4.5f, 12.5f, 9.5f, 17.6f, 19.8f, 6.6f)
        Glyph.Grid -> {
            for (x in floatArrayOf(7.4f, 16.6f)) for (y in floatArrayOf(7.4f, 16.6f)) {
                drawCircle(color, radius = 2.9f * u, center = o(x, y))
            }
        }
        Glyph.Sun -> {
            drawCircle(color, radius = 4.6f * u, center = o(12f, 12f), style = stroke)
            for (i in 0 until 8) {
                val a = Math.toRadians((i * 45).toDouble())
                val c = Math.cos(a).toFloat()
                val s = Math.sin(a).toFloat()
                line(12f + c * 6.6f, 12f + s * 6.6f, 12f + c * 9.4f, 12f + s * 9.4f)
            }
        }
        Glyph.Volume -> {
            val p = Path().apply {
                moveTo(3.4f * u, 9.2f * u)
                lineTo(7.4f * u, 9.2f * u)
                lineTo(12.4f * u, 4.4f * u)
                lineTo(12.4f * u, 19.6f * u)
                lineTo(7.4f * u, 14.8f * u)
                lineTo(3.4f * u, 14.8f * u)
                close()
            }
            drawPath(p, color)
            for (r in floatArrayOf(4.6f, 7.6f)) {
                drawArc(
                    color = color,
                    startAngle = -55f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = o(12.4f - r, 12f - r),
                    size = Size(2 * r * u, 2 * r * u),
                    style = stroke
                )
            }
        }
        Glyph.Battery -> {
            drawRoundRect(
                color = color,
                topLeft = o(2.6f, 7.4f),
                size = Size(16.4f * u, 9.2f * u),
                cornerRadius = CornerRadius(2.6f * u),
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = o(19.8f, 10.4f),
                size = Size(1.9f * u, 3.2f * u),
                cornerRadius = CornerRadius(0.9f * u)
            )
        }
        Glyph.Chip -> {
            drawRoundRect(
                color = color,
                topLeft = o(5.6f, 5.6f),
                size = Size(12.8f * u, 12.8f * u),
                cornerRadius = CornerRadius(2.4f * u),
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = o(9.4f, 9.4f),
                size = Size(5.2f * u, 5.2f * u),
                cornerRadius = CornerRadius(1.2f * u),
                style = Stroke(width = sw * 0.9f)
            )
            for (i in 0 until 3) {
                val p = 8.2f + i * 3.8f
                line(p, 2.6f, p, 5.4f); line(p, 18.6f, p, 21.4f)
                line(2.6f, p, 5.4f, p); line(18.6f, p, 21.4f, p)
            }
        }
        Glyph.ChevronDown -> poly(5.4f, 9f, 12f, 15.8f, 18.6f, 9f)
        Glyph.ChevronRight -> poly(9f, 5.4f, 15.8f, 12f, 9f, 18.6f)
        Glyph.More -> {
            for (x in floatArrayOf(5.5f, 12f, 18.5f)) drawCircle(color, radius = 1.7f * u, center = o(x, 12f))
        }
        Glyph.Pencil -> {
            poly(4f, 20f, 4.8f, 15.4f, 15.6f, 4.6f, 19.4f, 8.4f, 8.6f, 19.2f, close = true)
            line(4f, 20f, 8.6f, 19.2f)
        }
        Glyph.Trash -> {
            drawRoundRect(
                color = color,
                topLeft = o(5.4f, 7.2f),
                size = Size(13.2f * u, 13.4f * u),
                cornerRadius = CornerRadius(2f * u),
                style = stroke
            )
            line(3.6f, 6.2f, 20.4f, 6.2f)
            line(9.6f, 3.4f, 14.4f, 3.4f)
        }
        Glyph.Sparkle -> {
            poly(12f, 3f, 13.8f, 9.6f, 20.4f, 11.4f, 13.8f, 13.2f, 12f, 19.8f, 10.2f, 13.2f, 3.6f, 11.4f, 10.2f, 9.6f, close = true)
            poly(18.6f, 15.6f, 19.4f, 18.4f, 22.2f, 19.2f, 19.4f, 20f, 18.6f, 22.8f, 17.8f, 20f, 15f, 19.2f, 17.8f, 18.4f, close = true)
        }
        Glyph.Moon -> {
            val p = Path().apply {
                moveTo(15.6f * u, 3.4f * u)
                cubicTo(9.4f * u, 4.2f * u, 5.6f * u, 9.4f * u, 7.2f * u, 15.2f * u)
                cubicTo(8.6f * u, 20f * u, 13.6f * u, 22f * u, 18.6f * u, 20.2f * u)
                cubicTo(13.2f * u, 18.4f * u, 10.4f * u, 12.6f * u, 12.4f * u, 7.4f * u)
                cubicTo(13.2f * u, 5.4f * u, 14.2f * u, 4.2f * u, 15.6f * u, 3.4f * u)
                close()
            }
            drawPath(p, color)
        }
    }
}
