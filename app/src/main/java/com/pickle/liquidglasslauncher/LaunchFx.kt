package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Where an app was tapped, in root pixels — the origin of the zoom. */
class LaunchFx(
    val pkg: String,
    val label: String,
    val centerX: Float,
    val centerY: Float,
    val sidePx: Float
) {
    fun scaleRect(): android.graphics.Rect = android.graphics.Rect(
        (centerX - sidePx / 2f).roundToInt(),
        (centerY - sidePx / 2f).roundToInt(),
        (centerX + sidePx / 2f).roundToInt(),
        (centerY + sidePx / 2f).roundToInt()
    )
}

/**
 * The launch transition: the icon itself grows into a full-screen glass card, and only
 * when it has covered the screen does the real activity start (with
 * ActivityOptions.makeScaleUpAnimation coming from the same rectangle).
 */
@Composable
fun LaunchZoomOverlay(
    fx: LaunchFx?,
    model: LauncherModel,
    screenW: Float,
    screenH: Float
) {
    if (fx == null) return
    val density = LocalDensity.current
    val p = remember(fx) { Animatable(0f) }
    LaunchedEffect(fx) {
        p.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 620f))
    }
    val sideDp = with(density) { fx.sidePx.toDp() }
    val target = if (fx.sidePx > 0f) (maxOf(screenW, screenH) * 1.25f) / fx.sidePx else 12f
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f * p.value))
        )
        Box(
            Modifier
                .offset {
                    IntOffset(
                        (fx.centerX - fx.sidePx / 2f).roundToInt(),
                        (fx.centerY - fx.sidePx / 2f).roundToInt()
                    )
                }
                .size(sideDp)
                .graphicsLayer {
                    val s = 1f + (target - 1f) * p.value
                    scaleX = s
                    scaleY = s
                    translationX = (screenW / 2f - fx.centerX) * p.value
                    translationY = (screenH / 2f - fx.centerY) * p.value
                }
                .clip(RoundedCornerShape((fx.sidePx * p.value * 0.16f).dp))
                .border(
                    1.2.dp,
                    Color.White.copy(alpha = 0.35f + 0.3f * p.value),
                    RoundedCornerShape((fx.sidePx * p.value * 0.16f).dp)
                )
        ) {
            AppIcon(
                model = model,
                pkg = fx.pkg,
                label = fx.label,
                size = sideDp,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
