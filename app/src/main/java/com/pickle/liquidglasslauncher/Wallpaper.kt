package com.pickle.liquidglasslauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** The five wallpapers the home screen can show. */
enum class WallpaperStyle(val id: String, val label: String) {
    DeepSea("deep", "深海"),
    Aurora("aurora", "オーロラ"),
    Sunset("sunset", "サンセット"),
    Mono("mono", "モノクロ"),
    Device("device", "端末");

    companion object {
        fun fromId(id: String?): WallpaperStyle = values().firstOrNull { it.id == id } ?: DeepSea
    }
}

/**
 * Paints a wallpaper of the requested size. Everything is generated on the fly with
 * plain gradients, so the launcher keeps no big asset in the APK.
 */
fun renderWallpaper(context: Context, style: WallpaperStyle, width: Int, height: Int): ImageBitmap {
    val w = width.coerceIn(24, 3000)
    val h = height.coerceIn(24, 6000)
    if (style == WallpaperStyle.Device) {
        deviceWallpaper(context, w, h)?.let { return it }
    }
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    when (style) {
        WallpaperStyle.Aurora -> canvas.paintAurora()
        WallpaperStyle.Sunset -> canvas.paintSunset()
        WallpaperStyle.Mono -> canvas.paintMono()
        // Device falls back to the deep-sea look when the system wallpaper cannot be read.
        WallpaperStyle.DeepSea, WallpaperStyle.Device -> canvas.paintDeepSea()
    }
    return bitmap.asImageBitmap()
}

private fun deviceWallpaper(context: Context, w: Int, h: Int): ImageBitmap? = try {
    val drawable = WallpaperManager.getInstance(context).drawable
    if (drawable == null) null else drawable.toBitmap(w, h).asImageBitmap()
} catch (t: Throwable) {
    null
}

private fun Canvas.paintDeepSea() {
    fillVertical(
        0f to 0xFF03080F.toInt(),
        0.34f to 0xFF082A43.toInt(),
        0.70f to 0xFF061520.toInt(),
        1f to 0xFF020509.toInt()
    )
    glow(width * 0.18f, height * 0.10f, height * 0.52f, 0x6636C6E8)
    glow(width * 0.95f, height * 0.60f, height * 0.48f, 0x4D1A7A9E)
    glow(width * 0.48f, height * 1.02f, height * 0.42f, 0x3320C8D8)
}

private fun Canvas.paintAurora() {
    fillVertical(
        0f to 0xFF040B12.toInt(),
        0.50f to 0xFF07131C.toInt(),
        1f to 0xFF03070C.toInt()
    )
    glow(width * 0.80f, height * 0.09f, height * 0.42f, 0x8046E0A8.toInt())
    glow(width * 0.16f, height * 0.44f, height * 0.50f, 0x667B61FF)
    glow(width * 0.62f, height * 0.86f, height * 0.40f, 0x402FD8C8)
}

private fun Canvas.paintSunset() {
    fillVertical(
        0f to 0xFF22103A.toInt(),
        0.38f to 0xFF6E2A5E.toInt(),
        0.72f to 0xFFC4556B.toInt(),
        1f to 0xFFFFA45E.toInt()
    )
    glow(width * 0.50f, height * 0.99f, height * 0.38f, 0x99FFC07A.toInt())
    glow(width * 0.14f, height * 0.18f, height * 0.34f, 0x4D7B61FF)
}

private fun Canvas.paintMono() {
    fillVertical(
        0f to 0xFF08090B.toInt(),
        0.46f to 0xFF262A31.toInt(),
        1f to 0xFF0A0C0F.toInt()
    )
    glow(width * 0.72f, height * 0.16f, height * 0.52f, 0x33FFFFFF)
    glow(width * 0.20f, height * 0.86f, height * 0.46f, 0x1FFFFFFF)
}

private fun Canvas.fillVertical(vararg stops: Pair<Float, Int>) {
    val shader = LinearGradient(
        0f, 0f, 0f, height.toFloat(),
        stops.map { it.second }.toIntArray(),
        stops.map { it.first }.toFloatArray(),
        Shader.TileMode.CLAMP
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = shader
    drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
}

private fun Canvas.glow(cx: Float, cy: Float, radius: Float, color: Int) {
    if (radius <= 1f) return
    val shader = RadialGradient(cx, cy, radius, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = shader
    drawRect(cx - radius, cy - radius, cx + radius, cy + radius, paint)
}
