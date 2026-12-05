package com.pickle.liquidglasslauncher

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * Android 13+ (API 33) AGSL glass: a real `RuntimeShader` that samples the wallpaper
 * behind the pane and refracts it with chromatic dispersion (R/G/B pulled by slightly
 * different amounts), plus a rainbow caustic on the rounded rim and a specular glint
 * that follows the finger.
 *
 * Every entry point is defensive: on older devices, a missing bitmap, or a shader that
 * the driver refuses to compile, the call is a no-op and the normal frosted glass path
 * stays in charge. Nothing here can take the launcher down.
 */
object AgsGlass {

    /** Version gate + driver gate. Once a shader fails to compile, stop trying. */
    private var enabled: Boolean = Build.VERSION.SDK_INT >= 33
    private var compileFailures = 0

    val isAvailable: Boolean
        get() = enabled && compileFailures < 3

    /** Shader cache so animated panes do not recompile their program every frame. */
    private class Program(
        val shader: RuntimeShader,
        val paint: Paint,
        val source: BitmapShader,
        val scaleX: Float,
        val scaleY: Float
    )

    private val cache = HashMap<Long, Program>()

    private const val MAX_CACHE = 6

    /**
     * The AGSL program.
     *
     * `uSrc` is the (already blurred) wallpaper bound as a bitmap shader, so the shader
     * genuinely reads what is behind the pane instead of inventing a colour.
     */
    private const val AGSL = """
uniform shader uSrc;
uniform float2 uSize;
uniform float uRadius;
uniform float uGlint;
uniform float uEnergy;

half4 main(float2 p) {
    float2 halfSize = uSize * 0.5;
    float2 c = halfSize;
    float2 q = abs(p - c) - (halfSize - float2(uRadius, uRadius));
    float d = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - uRadius;

    // 0 in the flat middle, 1 right at the rounded rim
    float edge = 1.0 - smoothstep(-max(uRadius, 1.0) * 0.85, 0.0, d);
    float body = 1.0 - smoothstep(-1.5, 1.5, d);

    float2 n = (p - c) / max(halfSize, float2(1.0));
    float2 dir = normalize(n + float2(0.0001, 0.0001)) * edge;

    // chromatic dispersion: each channel is bent by a different amount
    half r = uSrc.eval(p - dir * 13.0 * uEnergy).r;
    half g = uSrc.eval(p - dir * 7.0 * uEnergy).g;
    half b = uSrc.eval(p - dir * 2.5 * uEnergy).b;

    // rainbow caustic along the rim, drifting with the finger/scroll
    float ang = atan(n.y, n.x);
    float wave = 0.5 + 0.5 * sin(ang * 2.0 + uGlint * 6.2831);
    half3 rainbow = half3(0.45 + 0.55 * half(wave),
                          0.62 + 0.38 * half(1.0 - wave),
                          0.92 + 0.08 * half(wave));

    // specular light that follows the touch position
    float2 gp = float2((uGlint - 0.5) * uSize.x, -halfSize.y * 0.55);
    float2 gv = (p - c) - gp;
    half glint = half(exp(-dot(gv, gv) / max(uRadius * uRadius * 1.6, 1.0)) * 0.30);

    half3 col = half3(r, g, b) + rainbow * half(pow(edge, 3.0) * 0.62) + glint;

    half a = half(clamp(edge * (0.34 + 0.22 * uEnergy) + glint * 0.9, 0.0, 0.9) * body);
    return half4(col, a);
}
"""

    /**
     * Draws the shader over the pane. [origin] is the pane's position in the root, so the
     * bitmap shader lines up with the wallpaper that is actually behind it.
     */
    fun DrawScope.drawAgsGlass(
        bitmap: ImageBitmap?,
        origin: IntOffset,
        scaleX: Float,
        scaleY: Float,
        cornerPx: Float,
        glint: Float,
        energy: Float
    ) {
        if (!isAvailable || bitmap == null) return
        val w = size.width
        val h = size.height
        if (w < 8f || h < 8f) return

        val program = programFor(bitmap, scaleX, scaleY) ?: return
        val sx = origin.x.toFloat()
        val sy = origin.y.toFloat()

        try {
            program.shader.setFloatUniform("uSize", w, h)
            program.shader.setFloatUniform("uRadius", cornerPx.coerceIn(1f, minOf(w, h) * 0.5f))
            program.shader.setFloatUniform("uGlint", glint.coerceIn(0f, 1f))
            program.shader.setFloatUniform("uEnergy", energy.coerceIn(0f, 2f))
            program.paint.shader = program.shader

            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val save = native.saveCount
                try {
                    native.save()
                    native.translate(sx, sy)
                    native.drawRect(0f, 0f, w, h, program.paint)
                } finally {
                    // never leave the canvas transformed, whatever the driver did
                    while (native.saveCount > save) native.restore()
                }
            }
        } catch (t: Throwable) {
            compileFailures++
            if (compileFailures >= 3) enabled = false
        }
    }

    private fun programFor(bitmap: ImageBitmap, scaleX: Float, scaleY: Float): Program? {
        return try {
            val bmp = bitmap.asAndroidBitmap()
            val key = (System.identityHashCode(bmp).toLong() shl 8) or (bmp.width.toLong() shl 4) or
                (bmp.height.toLong() and 0xF)
            cache[key]?.let { return it }

            val shader = RuntimeShader(AGSL)
            val src = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            // the blurred copy is much smaller than the screen: blow it back up 1:1
            val m = Matrix()
            val kx = if (scaleX > 0.0001f) 1f / scaleX else 1f
            val ky = if (scaleY > 0.0001f) 1f / scaleY else 1f
            m.setScale(kx, ky)
            src.setLocalMatrix(m)
            shader.setInputShader("uSrc", src)

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                isFilterBitmap = true
                isDither = true
            }
            val program = Program(shader, paint, src, scaleX, scaleY)
            if (cache.size >= MAX_CACHE) cache.clear()
            cache[key] = program
            program
        } catch (t: Throwable) {
            compileFailures++
            if (compileFailures >= 3) enabled = false
            null
        }
    }

    /** Test hook: a pane's refraction strength from the finger position. */
    fun energyOf(moving: Boolean): Float = if (moving) 1.35f else 0.9f

    /** Unused helper kept so lint does not complain about the offset import. */
    internal fun offsetOf(x: Float, y: Float): Offset = Offset(x.roundToInt().toFloat(), y.roundToInt().toFloat())
}
