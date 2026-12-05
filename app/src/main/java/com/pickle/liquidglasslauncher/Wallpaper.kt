package com.pickle.liquidglasslauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import androidx.core.graphics.ColorUtils
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** A rendered home wallpaper: the full picture plus a tiny pre-blurred copy used as glass refraction. */
data class WallpaperSet(
    val id: String,
    val full: ImageBitmap,
    val blurred: ImageBitmap?,
    val scaleX: Float,
    val scaleY: Float,
    val accent: Color
)

object Wallpapers {

    data class Preset(val id: String, val name: String, val accent: Color)

    val presets = listOf(
        Preset("deepsea", "深海ブルー", Color(0xFF43CBFF)),
        Preset("aurora", "オーロラ", Color(0xFF54FFC6)),
        Preset("sunset", "サンセット", Color(0xFFFF9B62)),
        Preset("mono", "モノクロ", Color(0xFFC6D8E8)),
        Preset("neon", "ネオン", Color(0xFFFF5FB4)),
        Preset("device", "端末の壁紙", Color(0xFF9FB0C0))
    )

    fun accentOf(id: String): Color = presets.firstOrNull { it.id == id }?.accent ?: Color(0xFF7DE3FF)

    /** Renders the requested wallpaper at (w, h) together with its blurred backdrop. */
    fun build(ctx: Context, id: String, w: Int, h: Int): WallpaperSet? {
        val width = w.coerceAtLeast(360)
        val height = h.coerceAtLeast(640)
        val full: Bitmap = try {
            if (id == "device") deviceWallpaper(ctx, width, height) ?: render(id, width, height)
            else render(id, width, height)
        } catch (t: Throwable) {
            try {
                render("deepsea", width, height)
            } catch (e: Throwable) {
                return null
            }
        }
        val smallW = max(24, width / 14)
        val smallH = max(24, height / 14)
        val small = try {
            Bitmap.createScaledBitmap(full, smallW, smallH, true)
        } catch (t: Throwable) {
            null
        }
        return WallpaperSet(
            id = id,
            full = full.asImageBitmap(),
            blurred = small?.asImageBitmap(),
            scaleX = smallW.toFloat() / full.width.toFloat(),
            scaleY = smallH.toFloat() / full.height.toFloat(),
            accent = accentOf(id)
        )
    }

    private fun deviceWallpaper(ctx: Context, w: Int, h: Int): Bitmap? {
        return try {
            val wm = WallpaperManager.getInstance(ctx)
            val d = wm.drawable ?: return null
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val iw = d.intrinsicWidth
            val ih = d.intrinsicHeight
            if (iw <= 0 || ih <= 0) {
                c.drawColor(AColor.rgb(6, 12, 22))
            } else {
                val scale = max(w.toFloat() / iw, h.toFloat() / ih)
                val dw = iw * scale
                val dh = ih * scale
                d.setBounds(
                    ((w - dw) / 2).toInt(),
                    ((h - dh) / 2).toInt(),
                    ((w + dw) / 2).toInt(),
                    ((h + dh) / 2).toInt()
                )
                d.draw(c)
            }
            bmp
        } catch (t: Throwable) {
            null
        }
    }

    // ---- painting helpers --------------------------------------------------

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val a1 = ColorUtils.setAlphaComponent(color, alpha.coerceIn(0, 255))
        val a2 = ColorUtils.setAlphaComponent(color, (alpha * 0.35f).toInt().coerceIn(0, 255))
        p.shader = RadialGradient(
            x, y, r.coerceAtLeast(1f),
            intArrayOf(a1, a2, AColor.TRANSPARENT),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(x, y, r, p)
    }

    private fun verticalGradient(c: Canvas, w: Int, h: Int, colors: IntArray, stops: FloatArray?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            colors,
            stops ?: FloatArray(colors.size) { it.toFloat() / (colors.size - 1).coerceAtLeast(1) },
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    private fun band(c: Canvas, w: Int, h: Int, path: Path, colors: IntArray, strokeWidth: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = strokeWidth
        p.strokeCap = Paint.Cap.ROUND
        p.shader = LinearGradient(
            0f, 0f, w.toFloat(), 0f, colors,
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        c.drawPath(path, p)
    }

    private fun vignette(c: Canvas, w: Int, h: Int, strength: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            w * 0.5f, h * 0.42f, max(w, h) * 0.78f,
            intArrayOf(AColor.TRANSPARENT, AColor.TRANSPARENT, ColorUtils.setAlphaComponent(AColor.BLACK, strength)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
    }

    private fun render(id: String, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fw = w.toFloat()
        val fh = h.toFloat()
        when (id) {
            "aurora" -> {
                verticalGradient(
                    c, w, h,
                    intArrayOf(0xFF03030D.toInt(), 0xFF070A20.toInt(), 0xFF040316.toInt(), 0xFF01010A.toInt()),
                    floatArrayOf(0f, 0.4f, 0.75f, 1f)
                )
                glow(c, fw * 0.32f, fh * 0.2f, fw * 0.95f, 0xFF3BFFB0.toInt(), 150)
                glow(c, fw * 0.82f, fh * 0.36f, fw * 0.8f, 0xFF7B5BFF.toInt(), 150)
                glow(c, fw * 0.18f, fh * 0.62f, fw * 0.7f, 0xFFFF6BD6.toInt(), 80)
                glow(c, fw * 0.55f, fh * 0.95f, fw * 0.9f, 0xFF1FE0C0.toInt(), 80)
                val p1 = Path().apply {
                    moveTo(-fw * 0.1f, fh * 0.42f)
                    cubicTo(fw * 0.25f, fh * 0.2f, fw * 0.55f, fh * 0.55f, fw * 1.1f, fh * 0.24f)
                }
                band(
                    c, w, h, p1,
                    intArrayOf(0x003BFFB0, 0x663BFFB0, 0x001F80FF), fh * 0.11f
                )
                val p2 = Path().apply {
                    moveTo(-fw * 0.1f, fh * 0.62f)
                    cubicTo(fw * 0.3f, fh * 0.45f, fw * 0.6f, fh * 0.8f, fw * 1.1f, fh * 0.5f)
                }
                band(
                    c, w, h, p2,
                    intArrayOf(0x008A5BFF, 0x558A5BFF, 0x0000D9FF), fh * 0.08f
                )
                vignette(c, w, h, 0xA0)
            }
            "sunset" -> {
                verticalGradient(
                    c, w, h,
                    intArrayOf(0xFF160820.toInt(), 0xFF3B1245.toInt(), 0xFF8A2A44.toInt(), 0xFFE4622E.toInt(), 0xFFFFB86B.toInt()),
                    floatArrayOf(0f, 0.3f, 0.55f, 0.8f, 1f)
                )
                glow(c, fw * 0.78f, fh * 0.74f, fw * 0.75f, 0xFFFFD9A0.toInt(), 190)
                glow(c, fw * 0.12f, fh * 0.24f, fw * 0.8f, 0xFFFF4D8D.toInt(), 90)
                val sun = Paint(Paint.ANTI_ALIAS_FLAG)
                sun.shader = RadialGradient(
                    fw * 0.78f, fh * 0.74f, fw * 0.16f,
                    intArrayOf(0xFFFFF3DC.toInt(), 0xCCFFD9A0.toInt(), 0x00FFD9A0),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                )
                c.drawCircle(fw * 0.78f, fh * 0.74f, fw * 0.16f, sun)
                val horizon = Paint(Paint.ANTI_ALIAS_FLAG)
                horizon.shader = LinearGradient(
                    0f, fh * 0.72f, 0f, fh * 0.76f,
                    intArrayOf(0x00FFFFFF, 0x44FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                c.drawRect(0f, fh * 0.72f, fw, fh * 0.76f, horizon)
                vignette(c, w, h, 0x88)
            }
            "mono" -> {
                verticalGradient(
                    c, w, h,
                    intArrayOf(0xFF07080B.toInt(), 0xFF181B21.toInt(), 0xFF0A0B0E.toInt()),
                    floatArrayOf(0f, 0.45f, 1f)
                )
                glow(c, fw * 0.28f, fh * 0.22f, fw * 0.85f, 0xFFFFFFFF.toInt(), 46)
                glow(c, fw * 0.8f, fh * 0.62f, fw * 0.7f, 0xFFCFE0F0.toInt(), 38)
                val line = Paint(Paint.ANTI_ALIAS_FLAG)
                line.strokeWidth = Math.max(1f, fw * 0.0018f)
                line.color = AColor.argb(14, 255, 255, 255)
                var x = -fh
                var i = 0
                while (x < fw + fh) {
                    c.drawLine(x, 0f, x + fh, fh, line)
                    x += fw * 0.09f
                    i++
                    if (i > 60) break
                }
                vignette(c, w, h, 0xB0)
            }
            "neon" -> {
                verticalGradient(
                    c, w, h,
                    intArrayOf(0xFF04030C.toInt(), 0xFF0C0620.toInt(), 0xFF05030F.toInt()),
                    floatArrayOf(0f, 0.5f, 1f)
                )
                glow(c, fw * 0.18f, fh * 0.26f, fw * 0.8f, 0xFFFF3D9E.toInt(), 140)
                glow(c, fw * 0.86f, fh * 0.56f, fw * 0.75f, 0xFF21E6FF.toInt(), 140)
                glow(c, fw * 0.45f, fh * 0.95f, fw * 0.9f, 0xFF7A2BFF.toInt(), 120)
                val ring = Paint(Paint.ANTI_ALIAS_FLAG)
                ring.style = Paint.Style.STROKE
                ring.strokeWidth = fw * 0.006f
                ring.color = AColor.argb(60, 255, 120, 220)
                c.drawCircle(fw * 0.5f, fh * 0.42f, fw * 0.55f, ring)
                vignette(c, w, h, 0x98)
            }
            else -> { // deepsea
                verticalGradient(
                    c, w, h,
                    intArrayOf(0xFF01060F.toInt(), 0xFF041A2E.toInt(), 0xFF06283F.toInt(), 0xFF020C18.toInt()),
                    floatArrayOf(0f, 0.42f, 0.74f, 1f)
                )
                glow(c, fw * 0.2f, fh * 0.16f, fw * 0.95f, 0xFF2FD8FF.toInt(), 130)
                glow(c, fw * 0.86f, fh * 0.5f, fw * 0.8f, 0xFF1B4DFF.toInt(), 130)
                glow(c, fw * 0.45f, fh * 0.98f, fw * 0.85f, 0xFF00E5C0.toInt(), 95)
                // soft light shafts
                val shaft = Paint(Paint.ANTI_ALIAS_FLAG)
                shaft.shader = LinearGradient(
                    fw * 0.1f, 0f, fw * 0.6f, fh,
                    intArrayOf(0x22FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
                )
                val path = Path().apply {
                    moveTo(fw * 0.08f, 0f)
                    lineTo(fw * 0.34f, 0f)
                    lineTo(fw * 0.62f, fh)
                    lineTo(fw * 0.3f, fh)
                    close()
                }
                c.drawPath(path, shaft)
                vignette(c, w, h, 0x9C)
            }
        }
        // subtle grain-free top sheen so the status bar icons stay readable
        val top = Paint(Paint.ANTI_ALIAS_FLAG)
        top.shader = LinearGradient(
            0f, 0f, 0f, fh * 0.22f,
            intArrayOf(0x33000000, 0x00000000), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, fw, fh * 0.22f, top)
        return bmp
    }

    /** Thumbnail for the wallpaper picker. */
    fun thumbnail(id: String, ctx: Context, w: Int, h: Int): ImageBitmap? {
        return try {
            render(id, w, h).asImageBitmap()
        } catch (t: Throwable) {
            null
        }
    }
}

/**
 * A very soft, slowly drifting light layer drawn over the wallpaper so the glass
 * cards catch moving reflections (pure draw-phase animation, no recomposition).
 */
@Composable
fun WallpaperShimmer(accent: Color, id: String) {
    if (id == "device") return
    val transition = rememberInfiniteTransition(label = "shimmer")
    val t1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(19000, easing = LinearEasing), RepeatMode.Reverse),
        label = "t1"
    )
    val t2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing), RepeatMode.Reverse),
        label = "t2"
    )
    Canvas(Modifier.fillMaxSize()) {
        val radius = size.minDimension * 0.85f
        val c1 = Offset(size.width * (0.1f + 0.7f * t1), size.height * (0.1f + 0.45f * t2))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.10f), Color.Transparent),
                center = c1,
                radius = radius
            ),
            radius = radius,
            center = c1
        )
        val radius2 = size.minDimension * 0.7f
        val c2 = Offset(size.width * (0.95f - 0.6f * t2), size.height * (0.85f - 0.5f * t1))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent),
                center = c2,
                radius = radius2
            ),
            radius = radius2,
            center = c2
        )
        // a slow diagonal specular sweep, like light moving across wet glass
        val sweepX = size.width * (-0.4f + 1.8f * t2)
        drawRect(
            brush = Brush.linearGradient(
                0f to Color.Transparent,
                0.45f to Color.White.copy(alpha = 0.035f),
                0.5f to Color.White.copy(alpha = 0.055f),
                0.55f to Color.White.copy(alpha = 0.035f),
                1f to Color.Transparent,
                start = Offset(sweepX - size.width * 0.35f, 0f),
                end = Offset(sweepX + size.width * 0.35f, size.height)
            )
        )
    }
}

/** Small helper kept for potential future use of polar art. */
private fun polar(cx: Float, cy: Float, r: Float, angle: Float): Offset =
    Offset(cx + r * cos(angle), cy + r * sin(angle))
