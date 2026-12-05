package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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

private val WEEK = arrayOf("日", "月", "火", "水", "木", "金", "土")

/**
 * The Today View: the page to the left of home, filled with big glass cards rather than
 * icons — the clock, the battery, the physics playground and the wallpaper studio.
 */
@Composable
fun TodayView(
    model: LauncherModel,
    now: Calendar,
    battery: BatteryInfo,
    freeMem: String,
    onLaunch: (String) -> Unit,
    onPhysics: () -> Unit,
    onWallpaper: () -> Unit,
    onControlCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Txt(
                        "${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日",
                        size = 26.sp,
                        weight = FontWeight.Bold
                    )
                    Txt(
                        "${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]}曜日 ・ Today View",
                        size = 11.sp,
                        color = LG.Sub
                    )
                }
                GlyphView(Glyph.Sparkle, size = 18.dp, color = LG.Cyan)
            }

            // big glass clock
            GlassSurface(
                modifier = Modifier.fillMaxWidth().height(146.dp),
                shape = RoundedCornerShape(34.dp),
                tint = Color.White.copy(alpha = 0.10f),
                borderAlpha = 0.7f,
                ags = true,
                agsEnergy = 1.3f,
                contentPadding = PaddingValues(20.dp),
                onClick = onControlCenter
            ) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(
                            formatTime(now),
                            size = 62.sp,
                            weight = FontWeight.Light,
                            letterSpacing = (-1.5).sp
                        )
                        Txt(
                            "${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日 ${WEEK[now.get(Calendar.DAY_OF_WEEK) - 1]}曜日",
                            size = 12.sp,
                            color = LG.Sub
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        StatusBattery(battery.percent, battery.charging)
                        Spacer(Modifier.height(6.dp))
                        Txt(
                            if (battery.percent >= 0) "${battery.percent}%" else "—",
                            size = 24.sp,
                            weight = FontWeight.Light
                        )
                        Txt("空き $freeMem", size = 10.sp, color = LG.Faint)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TodayCard(
                    title = "物理モード",
                    body = "アイコンが重力で落ちて跳ねる。振る・弾く・タップで波紋。",
                    glyph = Glyph.Chip,
                    modifier = Modifier.weight(1f),
                    onClick = onPhysics
                )
                TodayCard(
                    title = "壁紙",
                    body = "Liquid Glass がいちばん映える7枚から。",
                    glyph = Glyph.Wallpaper,
                    modifier = Modifier.weight(1f),
                    onClick = onWallpaper
                )
            }

            // app shortcuts
            val picks = remember(model.pages, model.dock) {
                (model.dock + model.pages.flatten()).filter { !it.isFolder }.distinctBy { it.pkg }.take(8)
            }
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                tint = Color(0xFF08131E).copy(alpha = 0.24f),
                borderAlpha = 0.7f,
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Txt("よく使うアプリ", size = 12.sp, weight = FontWeight.SemiBold, color = LG.Sub)
                    Spacer(Modifier.height(10.dp))
                    for (r in 0 until 2) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            for (c in 0 until 4) {
                                val item = picks.getOrNull(r * 4 + c)
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    if (item != null) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Box(
                                                Modifier
                                                    .size(52.dp)
                                                    .pointerInput(item.id) {
                                                        detectTapGestures { onLaunch(item.pkg) }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AppIcon(model = model, pkg = item.pkg, label = item.label, size = 52.dp)
                                            }
                                            Spacer(Modifier.height(5.dp))
                                            Txt(item.label, size = 9.sp, color = LG.Sub, align = androidx.compose.ui.text.style.TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                        if (r == 0) Spacer(Modifier.height(12.dp))
                    }
                }
            }

            // a little breathing "now" card so the page feels alive
            val t = rememberInfiniteTransition(label = "todayBreath")
            val glow by t.animateFloat(
                initialValue = 0.25f,
                targetValue = 0.85f,
                animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse),
                label = "glow"
            )
            GlassSurface(
                modifier = Modifier.fillMaxWidth().height(96.dp),
                shape = RoundedCornerShape(30.dp),
                tint = LG.Cyan.copy(alpha = 0.05f + 0.06f * glow),
                borderAlpha = 0.6f,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(LG.Cyan.copy(alpha = glow))
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Txt("Liquid Glass 4.0", size = 13.sp, weight = FontWeight.SemiBold)
                        Txt(
                            "自前ステータスバー・Dynamic Island・ロック画面・ズーム遷移、すべてこのOSの中に。",
                            size = 10.sp,
                            color = LG.Sub,
                            maxLines = 3
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayCard(
    title: String,
    body: String,
    glyph: Glyph,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = modifier.height(132.dp),
        shape = RoundedCornerShape(30.dp),
        tint = Color.White.copy(alpha = 0.09f),
        borderAlpha = 0.65f,
        contentPadding = PaddingValues(16.dp),
        onClick = onClick
    ) {
        Column(Modifier.fillMaxSize()) {
            GlyphView(glyph, size = 20.dp, color = LG.Cyan, stroke = 1.9.dp)
            Spacer(Modifier.weight(1f))
            Txt(title, size = 14.sp, weight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Txt(body, size = 9.5.sp, color = LG.Sub, maxLines = 3)
        }
    }
}

/** A tiny fake "now playing" strip used on the lock screen so it feels like a phone. */
@Composable
fun LockGlassChip(
    glyph: Glyph,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        tint = Color.White.copy(alpha = 0.12f),
        borderAlpha = 0.5f,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        onClick = onClick
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphView(glyph, size = 16.dp, color = LG.Cyan, stroke = 1.8.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Txt(title, size = 11.sp, weight = FontWeight.SemiBold)
                Txt(body, size = 9.sp, color = LG.Sub, maxLines = 1)
            }
        }
    }
}
