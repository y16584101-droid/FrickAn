@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.hazeChild
import kotlin.math.roundToInt

/** Pre-blurred wallpaper used to fake the refraction of a glass pane. */
@Immutable
class GlassBackdrop(
    val blurred: ImageBitmap,
    val scaleX: Float,
    val scaleY: Float
)

/** Accent colours used across the launcher. */
object LG {
    val Text = Color(0xFFF5FBFF)
    val Sub = Color(0xB8FFFFFF)
    val Faint = Color(0x66FFFFFF)
    val Cyan = Color(0xFF7DE3FF)
    val Deep = Color(0xFF06121E)
    val Danger = Color(0xFFFF6B81)
}

val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

/**
 * The live backdrop blurred by Haze. When it is present (Android 12+) every glass pane
 * blurs whatever is really behind it, every frame, on the GPU.
 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

/** Haze needs API 31 for RenderEffect-backed realtime blur. */
val hazeSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Finger/scroll driven highlight position (0..1). Read inside draw scope only, so
 * moving the finger repaints glass without recomposing anything.
 */
val LocalGlint = compositionLocalOf { mutableFloatStateOf(0.5f) }

/**
 * A Liquid Glass pane: it refracts the wallpaper behind it, adds a translucent
 * tint, a 1px specular rim and a moving sheen, and clips its content to [shape].
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color = Color.White.copy(alpha = 0.10f),
    borderAlpha: Float = 0.65f,
    refraction: Float = 1f,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    liveBlur: Boolean = true,
    ags: Boolean = false,
    agsEnergy: Float = 1f,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val backdrop = LocalGlassBackdrop.current
    val glint = LocalGlint.current
    val hazeState = LocalHazeState.current
    val interaction = remember { MutableInteractionSource() }
    var origin by remember { mutableStateOf(IntOffset.Zero) }

    // Real-time GPU blur of the live backdrop, or the pre-blurred bitmap as a fallback.
    val blurLive = liveBlur && hazeState != null && hazeSupported

    val clickModifier: Modifier = when {
        onClick != null && onLongClick != null -> Modifier.combinedClickable(
            interactionSource = interaction,
            indication = null,
            onLongClick = onLongClick,
            onClick = onClick
        )
        onClick != null -> Modifier.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick
        )
        else -> Modifier
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val p = coords.positionInRoot()
                origin = IntOffset(p.x.roundToInt(), p.y.roundToInt())
            }
            .clip(shape)
            .then(clickModifier)
            .then(
                if (blurLive && hazeState != null) {
                    Modifier.hazeChild(
                        state = hazeState,
                        shape = shape,
                        style = HazeStyle(
                            tint = Color.Transparent,
                            blurRadius = 22.dp,
                            noiseFactor = 0f
                        )
                    )
                } else Modifier
            )
            .drawWithContent {
                val outline = try {
                    shape.createOutline(size, layoutDirection, this)
                } catch (t: Throwable) {
                    null
                }
                drawGlassFill(
                    backdrop = backdrop,
                    origin = origin,
                    tint = tint,
                    refraction = refraction,
                    outline = outline,
                    borderAlpha = borderAlpha,
                    glint = glint.floatValue,
                    drawBackdrop = true,
                    // With live blur we keep a light pre-blurred base underneath, so a pane
                    // can never come out empty if a driver refuses the RenderEffect blur.
                    backdropAlpha = if (blurLive) 0.72f else 1f
                )
                drawContent()
                if (ags) {
                    val cornerPx = when (val o = outline) {
                        is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
                        else -> 0f
                    }
                    with(AgsGlass) {
                        drawAgsGlass(
                            bitmap = backdrop?.blurred,
                            origin = origin,
                            scaleX = backdrop?.scaleX ?: 0f,
                            scaleY = backdrop?.scaleY ?: 0f,
                            cornerPx = cornerPx,
                            glint = glint.floatValue,
                            energy = agsEnergy
                        )
                    }
                }
            }
    ) {
        Box(Modifier.padding(contentPadding), content = content)
    }
}

/** Draws the frosted fill, tint and rim of a glass pane. */
fun DrawScope.drawGlassFill(
    backdrop: GlassBackdrop?,
    origin: IntOffset,
    tint: Color,
    refraction: Float,
    outline: Outline? = null,
    borderAlpha: Float = 0.6f,
    glint: Float = 0.5f,
    drawBackdrop: Boolean = true,
    backdropAlpha: Float = 1f
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    if (drawBackdrop && backdrop != null) {
        val img = backdrop.blurred
        val imgW = img.width
        val imgH = img.height
        if (imgW > 0 && imgH > 0) {
            val srcX = (origin.x * backdrop.scaleX).roundToInt().coerceIn(0, (imgW - 1).coerceAtLeast(0))
            val srcY = (origin.y * backdrop.scaleY).roundToInt().coerceIn(0, (imgH - 1).coerceAtLeast(0))
            val srcW = (w * backdrop.scaleX).roundToInt().coerceIn(1, (imgW - srcX).coerceAtLeast(1))
            val srcH = (h * backdrop.scaleY).roundToInt().coerceIn(1, (imgH - srcY).coerceAtLeast(1))
            drawImage(
                image = img,
                srcOffset = IntOffset(srcX, srcY),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                alpha = backdropAlpha.coerceIn(0f, 1f),
                filterQuality = FilterQuality.Low
            )
            // Refraction lift: glass brightens and cools what is behind it.
            drawRect(Color.White.copy(alpha = 0.055f * refraction * backdropAlpha))
        }
    }

    drawRect(tint)
    drawRect(
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.16f),
                Color.White.copy(alpha = 0.02f),
                Color.Transparent,
                Color.Black.copy(alpha = 0.10f)
            ),
            startY = 0f,
            endY = h
        )
    )

    // moving specular sheen
    val sweep = w * (glint.coerceIn(0f, 1f) - 0.5f) * 1.15f
    drawRect(
        brush = Brush.linearGradient(
            0f to Color.Transparent,
            0.42f to Color.White.copy(alpha = 0.05f),
            0.5f to Color.White.copy(alpha = 0.11f),
            0.58f to Color.White.copy(alpha = 0.05f),
            1f to Color.Transparent,
            start = Offset(w / 2f + sweep - w * 0.6f, 0f),
            end = Offset(w / 2f + sweep + w * 0.6f, h)
        )
    )

    // rim: bright at the top-left, dim at the bottom-right (1px-ish)
    val rimBrush = Brush.linearGradient(
        0f to Color.White.copy(alpha = borderAlpha),
        0.4f to Color.White.copy(alpha = borderAlpha * 0.20f),
        0.7f to Color.White.copy(alpha = borderAlpha * 0.10f),
        1f to Color.White.copy(alpha = borderAlpha * 0.45f),
        start = Offset.Zero,
        end = Offset(w, h)
    )
    val rimWidth = 1.1.dp.toPx()
    if (outline != null) {
        val path = when (outline) {
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
            else -> (outline as? Outline.Generic)?.path
        }
        if (path != null) {
            drawPath(path, rimBrush, style = Stroke(width = rimWidth))
        } else {
            drawRect(brush = rimBrush, style = Stroke(width = rimWidth))
        }
    } else {
        drawRect(brush = rimBrush, style = Stroke(width = rimWidth))
    }
    // inner top gloss
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.White.copy(alpha = 0.26f), Color.Transparent),
            startY = 0f,
            endY = h * 0.22f
        ),
        topLeft = Offset(0f, 0f),
        size = Size(w, (h * 0.22f).coerceAtLeast(0f))
    )
}

/** Text helper so every label shares the same crisp, slightly shadowed look. */
@Composable
fun Txt(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = LG.Text,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    align: TextAlign? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    shadow: Boolean = false,
    overflow: TextOverflow = TextOverflow.Ellipsis
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size,
            fontWeight = weight,
            letterSpacing = letterSpacing,
            textAlign = align ?: TextAlign.Start,
            shadow = if (shadow) {
                Shadow(color = Color.Black.copy(alpha = 0.45f), offset = Offset(0f, 1.5f), blurRadius = 6f)
            } else null
        ),
        maxLines = maxLines,
        overflow = overflow
    )
}

/** A round glass button. */
@Composable
fun GlassCircle(
    size: Dp,
    modifier: Modifier = Modifier,
    tint: Color = Color.White.copy(alpha = 0.12f),
    borderAlpha: Float = 0.6f,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier.size(size),
        shape = CircleShape,
        tint = tint,
        borderAlpha = borderAlpha,
        onClick = onClick
    ) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center, content = content)
    }
}

/** Thin glass separator. */
@Composable
fun GlassDivider(modifier: Modifier = Modifier, alpha: Float = 0.14f) {
    Box(
        modifier
            .background(Color.White.copy(alpha = alpha))
    )
}
