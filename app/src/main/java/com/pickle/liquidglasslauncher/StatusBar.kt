@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** iOS-style signal bars drawn from primitives (no bitmap, scales to any density). */
@Composable
fun SignalBars(color: Color = Color.White, height: Int = 11) {
    Row(
        Modifier.height(height.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (i in 0 until 4) {
            Box(
                Modifier
                    .width(3.dp)
                    .height((3 + i * 2.4f).dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(color.copy(alpha = if (i < 4) 0.95f else 0.35f))
            )
        }
    }
}

/** Battery pill: outline + fill level, with a charging bolt slot. */
@Composable
fun StatusBattery(percent: Int, charging: Boolean, color: Color = Color.White) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (charging) {
            GlyphView(Glyph.Flash, size = 8.dp, color = LG.Cyan, stroke = 1.4.dp)
            Spacer(Modifier.width(2.dp))
        }
        Box(
            Modifier
                .width(24.dp)
                .height(12.dp)
                .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(3.5.dp))
                .padding(1.6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(2.dp))
                    .background(color.copy(alpha = if (percent in 1..20) 0.85f else 0.95f))
                    .graphicsLayer {
                        val f = if (percent < 0) 0.6f else (percent / 100f).coerceIn(0.06f, 1f)
                        scaleX = f
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    }
            )
        }
        Spacer(Modifier.width(3.dp))
        Box(
            Modifier
                .width(2.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(color.copy(alpha = 0.45f))
        )
    }
}

/**
 * The launcher's own status bar, drawn over a hidden system bar: the time on the left and
 * signal / Wi-Fi / battery on the right, with the Dynamic Island floating in the middle.
 */
@Composable
fun IOSStatusBar(
    now: Calendar,
    battery: BatteryInfo,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(46.dp)
            .padding(horizontal = 24.dp)
            .pointerInput(Unit) { detectTapGestures { onTap() } },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Txt(
            String.format(Locale.US, "%d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)),
            size = 15.sp,
            weight = FontWeight.SemiBold,
            color = Color.White
        )
        Spacer(Modifier.weight(1f))
        SignalBars()
        Spacer(Modifier.width(6.dp))
        GlyphView(Glyph.Wifi, size = 13.dp, color = Color.White, stroke = 1.8.dp)
        Spacer(Modifier.width(6.dp))
        StatusBattery(battery.percent, battery.charging)
    }
}

/**
 * A Dynamic Island that really behaves like one: collapsed it is a black pill with the
 * time; tapped it springs open (low damping, so it overshoots and settles) into a glass
 * card with the clock, battery, free memory and two quick actions.
 */
@Composable
fun DynamicIsland(
    now: Calendar,
    battery: BatteryInfo,
    freeMem: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    onLock: () -> Unit,
    onPhysics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(expanded) {
        p.animateTo(
            if (expanded) 1f else 0f,
            spring(dampingRatio = 0.46f, stiffness = 420f)
        )
    }
    val progress = p.value
    val w = 118f + (300f - 118f) * progress
    val h = 33f + (104f - 33f) * progress
    Box(
        modifier
            .width(w.dp)
            .height(h.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(Color(0xFF05070A).copy(alpha = 0.94f))
            .border(0.8.dp, Color.White.copy(alpha = 0.10f + 0.14f * progress), RoundedCornerShape(34.dp))
            .pointerInput(Unit) {
                detectTapGestures {
                    onToggle()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // collapsed face
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = (1f - progress * 2.4f).coerceIn(0f, 1f)
                    scaleX = 1f - progress * 0.15f
                    scaleY = 1f - progress * 0.15f
                },
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (battery.charging) Color(0xFF5BFF9E) else LG.Cyan)
                )
                Spacer(Modifier.width(7.dp))
                Txt(
                    String.format(Locale.US, "%d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)),
                    size = 13.sp,
                    weight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
        // expanded face
        if (progress > 0.25f) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .graphicsLayer {
                        alpha = ((progress - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        scaleX = 0.88f + progress * 0.12f
                        scaleY = 0.88f + progress * 0.12f
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Txt(
                        String.format(Locale.US, "%d:%02d", now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE)),
                        size = 30.sp,
                        weight = FontWeight.Light,
                        color = Color.White
                    )
                    Txt(
                        "バッテリー " + (if (battery.percent >= 0) "${battery.percent}%" else "—") +
                            " ・ 空き $freeMem",
                        size = 10.sp,
                        color = LG.Sub
                    )
                }
                Spacer(Modifier.width(8.dp))
                QuickIslandButton(Glyph.Settings, "ロック", onLock)
                if (expanded) Spacer(Modifier.width(8.dp))
                QuickIslandButton(Glyph.Chip, "物理", onPhysics)
            }
        }
    }
}

@Composable
private fun QuickIslandButton(glyph: Glyph, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        GlassCircle(
            size = 38.dp,
            tint = Color.White.copy(alpha = 0.14f),
            borderAlpha = 0.5f,
            onClick = onClick
        ) {
            GlyphView(glyph, size = 15.dp, color = LG.Text, stroke = 1.8.dp)
        }
        Spacer(Modifier.height(3.dp))
        Txt(label, size = 8.sp, color = LG.Sub)
    }
}

/** iOS home indicator: the thin white bar at the bottom of the screen. */
@Composable
fun HomeBar(modifier: Modifier = Modifier, activeAlpha: Float = 0.9f) {
    Box(
        modifier
            .padding(bottom = 7.dp)
            .width(134.dp)
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color.White.copy(alpha = activeAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.fillMaxSize())
    }
}

/** Slow page dot that stretches the dot nearest the current page as you swipe. */
@Composable
fun StretchyPageIndicator(
    count: Int,
    pagerState: androidx.compose.foundation.pager.PagerState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count) {
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = 7.dp, height = 7.dp)
                    .graphicsLayer {
                        // read in the layer phase: swiping never recomposes the pager
                        val live = pagerState.currentPage + pagerState.currentPageOffsetFraction
                        val d = abs(live - i).coerceIn(0f, 2f)
                        val hug = (1f - d).coerceIn(0f, 1f)
                        val s = 1f + 1.7f * hug
                        scaleX = s
                        scaleY = 1f - 0.18f * hug
                        alpha = 0.30f + 0.62f * hug
                    }
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White)
            )
        }
    }
}
