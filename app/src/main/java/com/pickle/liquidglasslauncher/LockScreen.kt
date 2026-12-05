package com.pickle.liquidglasslauncher

import android.content.Intent
import android.provider.MediaStore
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

private val WEEK_JP = arrayOf("日曜日", "月曜日", "火曜日", "水曜日", "木曜日", "金曜日", "土曜日")

/**
 * The lock screen: a big glass clock over the wallpaper, a swipe-up handle and the two
 * round torch / camera buttons. Sliding up flings the whole sheet away and the springboard
 * behind gathers its icons — the unlock animation.
 */
@Composable
fun LockScreenOverlay(
    visible: Boolean,
    now: Calendar,
    battery: BatteryInfo,
    freeMem: String,
    bridge: SystemBridge,
    topInset: androidx.compose.ui.unit.Dp,
    onUnlocked: () -> Unit
) {
    if (!visible) return
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val drag = rememberSpringFloat(0f)
    val heightPx = with(density) { 900.dp.toPx() }

    val hint = rememberInfiniteTransition(label = "lockHint")
    val bob by hint.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "bob"
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x66000000), Color(0x22000000), Color(0x88000000))
                )
            )
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        if (drag.value < -heightPx * 0.18f) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                drag.animateTo(
                                    -heightPx * 1.15f,
                                    velocity = -2600f,
                                    dampingRatio = 0.92f,
                                    stiffness = 520f
                                )
                                onUnlocked()
                            }
                        } else {
                            drag.animateTo(0f, dampingRatio = 0.42f, stiffness = 380f)
                        }
                    },
                    onDragCancel = {
                        scope.launch { drag.animateTo(0f, dampingRatio = 0.6f, stiffness = 420f) }
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag.snap((drag.value + amount.y).coerceIn(-heightPx * 1.15f, 0f))
                    }
                )
            }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = drag.value
                    val f = (-drag.value / heightPx).coerceIn(0f, 1f)
                    alpha = 1f - f * 0.85f
                    scaleX = 1f - f * 0.06f
                    scaleY = 1f - f * 0.06f
                }
                .padding(top = topInset)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(18.dp))
            Txt("🔒", size = 15.sp, color = LG.Sub, align = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Txt(
                "${now.get(Calendar.MONTH) + 1}月${now.get(Calendar.DAY_OF_MONTH)}日 ${WEEK_JP[now.get(Calendar.DAY_OF_WEEK) - 1]}",
                size = 15.sp,
                color = Color.White.copy(alpha = 0.86f),
                weight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Txt(
                formatTime(now),
                size = 88.sp,
                weight = FontWeight.Light,
                letterSpacing = (-2).sp,
                shadow = true
            )
            Spacer(Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LockGlassChip(
                    glyph = Glyph.Battery,
                    title = if (battery.percent >= 0) "${battery.percent}%" else "—",
                    body = if (battery.charging) "充電中" else "バッテリー",
                    modifier = Modifier.width(132.dp)
                )
                LockGlassChip(
                    glyph = Glyph.Chip,
                    title = "空き $freeMem",
                    body = "メモリ",
                    modifier = Modifier.width(132.dp)
                )
            }

            Spacer(Modifier.weight(1f))

            // round torch / camera buttons, like the lock screen corners
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LockRoundButton(Glyph.Flash, if (bridge.torchOn) "ライト ON" else "ライト") {
                    bridge.toggleTorch()
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                LockRoundButton(Glyph.Search, "カメラ") {
                    try {
                        val i = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(i)
                    } catch (t: Throwable) {
                        android.widget.Toast.makeText(context, "カメラを開けませんでした", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Txt(
                "上にスワイプしてロック解除",
                size = 11.sp,
                color = Color.White.copy(alpha = 0.55f + 0.35f * (1f - bob)),
                align = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            GlyphView(
                Glyph.ChevronDown,
                size = 16.dp,
                color = Color.White.copy(alpha = 0.55f),
                stroke = 2.dp
            )
            Spacer(Modifier.height(26.dp))
        }
    }
}

@Composable
private fun LockRoundButton(glyph: Glyph, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .pointerInput(Unit) {
                    detectTapGestures { onClick() }
                },
            contentAlignment = Alignment.Center
        ) {
            GlyphView(glyph, size = 22.dp, color = Color.White, stroke = 1.8.dp)
        }
        Spacer(Modifier.height(6.dp))
        Txt(label, size = 9.sp, color = Color.White.copy(alpha = 0.7f))
    }
}
