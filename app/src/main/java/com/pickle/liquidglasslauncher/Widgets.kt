package com.pickle.liquidglasslauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

data class BatteryInfo(val percent: Int, val charging: Boolean, val present: Boolean)

private fun parseBattery(intent: Intent?): BatteryInfo {
    if (intent == null) return BatteryInfo(-1, false, false)
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)
    val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryInfo(percent, charging, present)
}

@Composable
fun rememberBattery(): BatteryInfo {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf(BatteryInfo(-1, false, false)) }
    DisposableEffect(ctx) {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                info = parseBattery(intent)
            }
        }
        try {
            val sticky = ctx.registerReceiver(null, filter)
            if (sticky != null) info = parseBattery(sticky)
        } catch (t: Throwable) {
        }
        try {
            ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (t: Throwable) {
        }
        onDispose {
            try {
                ctx.unregisterReceiver(receiver)
            } catch (t: Throwable) {
            }
        }
    }
    return info
}

@Composable
fun rememberFreeMemory(model: LauncherModel): String {
    var text by remember { mutableStateOf(model.freeMemoryText()) }
    LaunchedEffect(Unit) {
        while (true) {
            text = model.freeMemoryText()
            delay(5000)
        }
    }
    return text
}

@Composable
fun rememberNow(): Calendar {
    var now by remember { mutableStateOf(Calendar.getInstance()) }
    LaunchedEffect(Unit) {
        while (true) {
            val c = Calendar.getInstance()
            if (c.get(Calendar.MINUTE) != now.get(Calendar.MINUTE) ||
                c.get(Calendar.HOUR_OF_DAY) != now.get(Calendar.HOUR_OF_DAY)
            ) {
                now = c
            }
            delay(1000)
        }
    }
    return now
}

fun formatTime(c: Calendar): String =
    String.format(Locale.US, "%d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))

fun formatDate(c: Calendar): String {
    val dow = listOf("日", "月", "火", "水", "木", "金", "土")[c.get(Calendar.DAY_OF_WEEK) - 1]
    return "${c.get(Calendar.MONTH) + 1}月${c.get(Calendar.DAY_OF_MONTH)}日(${dow})"
}

private fun placeholderBrush(seed: String): Brush {
    val h = (abs(seed.hashCode()) % 360).toFloat()
    return Brush.linearGradient(
        listOf(
            Color.hsl(h, 0.55f, 0.58f),
            Color.hsl((h + 45f) % 360f, 0.60f, 0.36f)
        )
    )
}

/** App icon with a graceful gradient placeholder while the real icon loads. */
/**
 * Every app icon is re-drawn inside the same OS squircle with a glass rim, so Play Store,
 * Samsung and sticker icons all look like one system's icons.
 */
@Composable
fun AppIcon(
    model: LauncherModel,
    pkg: String,
    label: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val bmp = model.icons[pkg]
    SquircleIcon(
        label = label,
        size = size,
        modifier = modifier,
        bitmap = bmp
    )
}

/** Clock + date + battery + memory glass widget at the top of home. */
@Composable
fun TopWidget(
    model: LauncherModel,
    battery: BatteryInfo,
    onControlCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val now = rememberNow()
    val freeMem = rememberFreeMemory(model)
    val style = model.widgetStyle
    val height by animateFloatAsState(
        targetValue = when (style) {
            2 -> 66f
            1 -> 86f
            else -> 122f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
        label = "widgetHeight"
    )

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(height.dp)
            .animateContentSize(),
        shape = RoundedCornerShape(30.dp),
        tint = Color.White.copy(alpha = 0.09f),
        contentPadding = PaddingValues(horizontal = 20.dp),
        ags = true,
        agsEnergy = 1.15f,
        onClick = { model.cycleWidgetStyle() }
    ) {
        when (style) {
            1 -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Txt(formatTime(now), size = 32.sp, weight = FontWeight.Light, letterSpacing = (-0.5).sp)
                Spacer(Modifier.width(10.dp))
                Txt(formatDate(now), size = 12.sp, color = LG.Sub)
                Spacer(Modifier.weight(1f))
                BatteryPill(battery)
                Spacer(Modifier.width(8.dp))
                Txt("空き $freeMem", size = 11.sp, color = LG.Sub)
                Spacer(Modifier.width(10.dp))
                ControlButton(onControlCenter, 34.dp)
            }
            2 -> Row(
                Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Txt(formatTime(now), size = 28.sp, weight = FontWeight.Light)
                Spacer(Modifier.weight(1f))
                GlyphView(Glyph.Sparkle, size = 16.dp, color = LG.Cyan.copy(alpha = 0.9f))
                Spacer(Modifier.width(8.dp))
                Txt("Liquid Glass", size = 12.sp, color = LG.Sub)
            }
            else -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(
                        formatTime(now),
                        size = 46.sp,
                        weight = FontWeight.Light,
                        letterSpacing = (-1.5).sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Txt(formatDate(now), size = 13.sp, color = LG.Sub)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphView(Glyph.Chip, size = 13.dp, color = LG.Sub)
                        Spacer(Modifier.width(6.dp))
                        Txt("空きメモリ $freeMem", size = 11.sp, color = LG.Sub)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
                    BatteryPill(battery, big = true)
                    Spacer(Modifier.height(12.dp))
                    ControlButton(onControlCenter, 40.dp)
                }
            }
        }
    }
}

@Composable
private fun BatteryPill(battery: BatteryInfo, big: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (battery.charging) {
            GlyphView(Glyph.Flash, size = if (big) 15.dp else 12.dp, color = LG.Cyan)
            Spacer(Modifier.width(3.dp))
        } else {
            GlyphView(Glyph.Battery, size = if (big) 17.dp else 14.dp, color = LG.Sub)
            Spacer(Modifier.width(5.dp))
        }
        Txt(
            if (battery.percent >= 0) "${battery.percent}%" else "—",
            size = if (big) 17.sp else 12.sp,
            color = LG.Text,
            weight = if (big) FontWeight.Medium else FontWeight.Normal
        )
    }
}

@Composable
private fun ControlButton(onClick: () -> Unit, size: Dp) {
    GlassCircle(size = size, tint = Color.White.copy(alpha = 0.14f), onClick = onClick) {
        GlyphView(Glyph.Sliders, size = size * 0.5f, color = LG.Text)
    }
}

/** Floating Liquid Glass dock with the user's four favourite apps. */
@Composable
fun Dock(
    model: LauncherModel,
    modifier: Modifier = Modifier,
    onLaunch: ((HomeItem, Float, Float, Float) -> Unit)? = null
) {
    val items = model.dock
    if (items.isEmpty()) return
    val breathe = rememberInfiniteTransition(label = "dockBreathe")
    val glow by breathe.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = androidx.compose.animation.core.FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dockGlow"
    )
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .graphicsLayer {
                val s = 1f + 0.012f * glow
                scaleX = s
                scaleY = s
            },
        shape = RoundedCornerShape(34.dp),
        tint = Color.White.copy(alpha = 0.10f + 0.03f * glow),
        contentPadding = PaddingValues(horizontal = 8.dp),
        ags = true,
        agsEnergy = 1.25f + 0.35f * glow
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            for (item in items) {
                DockItem(model = model, item = item, onLaunch = onLaunch)
            }
        }
    }
}

@Composable
private fun DockItem(
    model: LauncherModel,
    item: HomeItem,
    onLaunch: ((HomeItem, Float, Float, Float) -> Unit)? = null
) {
    // real spring: the icon sinks under the finger, then pops past 1.0 and settles
    val scale = rememberSpringFloat(1f)
    var cx by remember { mutableStateOf(0f) }
    var cy by remember { mutableStateOf(0f) }
    var side by remember { mutableStateOf(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .size(72.dp)
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                cx = b.center.x
                cy = b.center.y
                side = minOf(b.width, b.height).coerceAtLeast(1f)
            }
            .clip(RoundedCornerShape(22.dp))
            .pointerInput(item.id) {
                detectTapGestures(
                    onPress = {
                        scale.pressDown(0.76f)
                        val released = tryAwaitRelease()
                        if (released) scale.popUp(10f) else scale.settle()
                    },
                    onTap = {
                        scope.launch {
                            delay(45)
                            if (onLaunch != null && !item.isFolder) onLaunch(item, cx, cy, side)
                            else model.launch(item.pkg)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        AppIcon(
            model = model,
            pkg = item.pkg,
            label = item.label,
            size = 54.dp,
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
        )
    }
}

/** Page indicator dots; the current page grows into a glass capsule. */
@Composable
fun PageIndicator(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count) {
            val selected = i == current
            val w by animateFloatAsState(
                targetValue = if (selected) 18f else 6f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
                label = "dotW"
            )
            val a by animateFloatAsState(
                targetValue = if (selected) 0.95f else 0.35f,
                animationSpec = tween(220),
                label = "dotA"
            )
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(width = w.dp, height = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = a))
            )
        }
    }
}

/** The Spotlight entry pill that sits above the dock. */
@Composable
fun SearchPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(20.dp),
        tint = Color.White.copy(alpha = 0.12f),
        borderAlpha = 0.55f,
        contentPadding = PaddingValues(horizontal = 16.dp),
        ags = true,
        onClick = onClick
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            GlyphView(Glyph.Search, size = 15.dp, color = LG.Sub, stroke = 1.6.dp)
            Spacer(Modifier.width(7.dp))
            Txt("検索", size = 13.sp, color = LG.Sub)
        }
    }
}

/** Tiny pulsing ring used on the "new app installed" style badges. */
@Composable
fun PulseDot(color: Color, size: Dp = 8.dp, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "pulse")
    val a by t.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulseA"
    )
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = a))
    )
}
