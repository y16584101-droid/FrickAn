package com.pickle.liquidglasslauncher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * A true squircle (superellipse, |x/a|^n + |y/b|^n = 1) rather than a rounded rectangle.
 *
 * The continuous curvature is what makes an icon read as "iOS" instead of "Android with
 * big corners": the flat sides flow into the corner instead of meeting it at a seam.
 */
class SquircleShape(private val exponent: Float = 4.6f) : Shape {

    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline = Outline.Generic(squirclePath(size.width, size.height, exponent))
}

/** The squircle as a Path, sampled from the superellipse. */
fun squirclePath(w: Float, h: Float, exponent: Float = 4.6f, steps: Int = 96): Path {
    val path = Path()
    if (w <= 0f || h <= 0f) return path
    val a = w / 2f
    val b = h / 2f
    val e = 2f / exponent
    for (i in 0..steps) {
        val t = (i.toFloat() / steps.toFloat()) * 2f * PI.toFloat()
        val ct = cos(t)
        val st = sin(t)
        val x = a * sign(ct) * abs(ct).pow(e)
        val y = b * sign(st) * abs(st).pow(e)
        if (i == 0) path.moveTo(a + x, b + y) else path.lineTo(a + x, b + y)
    }
    path.close()
    return path
}

/**
 * A uniform OS icon tile: every app is drawn inside the same squircle, with a faint glass
 * base, a 1px specular rim and a top gloss — so a Play Store icon, a Samsung icon and a
 * white-sticker icon all end up looking like they belong to the same system.
 */
@Composable
fun SquircleIcon(
    label: String,
    size: Dp,
    modifier: Modifier = Modifier,
    bitmap: androidx.compose.ui.graphics.ImageBitmap? = null,
    rimAlpha: Float = 1f
) {
    val shape = remember { SquircleShape() }
    Box(
        modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.24f),
                        Color.White.copy(alpha = 0.10f)
                    )
                )
            )
            .drawWithContent {
                drawContent()
                val w = this.size.width
                val h = this.size.height
                // specular rim, bright at the top-left
                val path = squirclePath(w, h)
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.62f * rimAlpha),
                        0.42f to Color.White.copy(alpha = 0.12f * rimAlpha),
                        0.72f to Color.White.copy(alpha = 0.06f * rimAlpha),
                        1f to Color.White.copy(alpha = 0.38f * rimAlpha),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    ),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                // top gloss
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.20f * rimAlpha), Color.Transparent),
                        startY = 0f,
                        endY = h * 0.42f
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = label,
                modifier = Modifier.fillMaxSize().padding(size * 0.075f),
                contentScale = ContentScale.Fit
            )
        } else {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Txt(
                    text = label.take(1).uppercase(Locale.getDefault()),
                    size = (size.value * 0.40f).sp,
                    color = Color.White.copy(alpha = 0.95f),
                    weight = FontWeight.SemiBold
                )
            }
        }
    }
}
