package com.pickle.liquidglasslauncher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlin.math.roundToInt

/* ------------------------------------------------------------------------------------ */
/* Live device readings                                                                  */
/* ------------------------------------------------------------------------------------ */

data class DeviceModel(
    val batteryPercent: Int = 0,
    val charging: Boolean = false,
    val temperatureC: Float = 0f,
    val freeRamGb: Double = 0.0,
    val totalRamGb: Double = 0.0,
    val storageUsedPercent: Int = 0,
    val storageFreeGb: Double = 0.0
) {
    val ramUsedPercent: Int
        get() = if (totalRamGb > 0.0) (((totalRamGb - freeRamGb) / totalRamGb) * 100).roundToInt() else 0
}

private data class BatteryReading(
    val percent: Int = 0,
    val charging: Boolean = false,
    val temperatureC: Float = 0f
)

private fun readBattery(intent: Intent?): BatteryReading {
    if (intent == null) return BatteryReading()
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val percent = if (level >= 0 && scale > 0) level * 100 / scale else 0
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryReading(percent, charging, temp)
}

private fun readMemory(context: Context): Pair<Double, Double> = try {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(info)
    val gb = 1024.0 * 1024.0 * 1024.0
    Pair(info.availMem / gb, info.totalMem / gb)
} catch (t: Throwable) {
    Pair(0.0, 0.0)
}

private fun readStorage(): Pair<Int, Double> = try {
    val stat = StatFs(Environment.getDataDirectory().path)
    val total = stat.blockCountLong * stat.blockSizeLong
    val free = stat.availableBlocksLong * stat.blockSizeLong
    val gb = 1024.0 * 1024.0 * 1024.0
    Pair(if (total > 0) (((total - free) * 100) / total).toInt() else 0, free / gb)
} catch (t: Throwable) {
    Pair(0, 0.0)
}

@Composable
fun rememberDeviceModel(): DeviceModel {
    val context = LocalContext.current
    var battery by remember {
        mutableStateOf(readBattery(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))))
    }
    DisposableEffect(context) {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                battery = readBattery(intent)
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val memory by produceState(initialValue = readMemory(context), context) {
        while (true) {
            value = readMemory(context)
            delay(10_000)
        }
    }
    val storage by produceState(initialValue = readStorage()) {
        while (true) {
            value = readStorage()
            delay(30_000)
        }
    }
    return DeviceModel(
        batteryPercent = battery.percent,
        charging = battery.charging,
        temperatureC = battery.temperatureC,
        freeRamGb = memory.first,
        totalRamGb = memory.second,
        storageUsedPercent = storage.first,
        storageFreeGb = storage.second
    )
}

/* ------------------------------------------------------------------------------------ */
/* Weather (Open-Meteo, no key, cached for 30 minutes)                                   */
/* ------------------------------------------------------------------------------------ */

data class WeatherNow(val temperature: Int, val glyph: String)

private object WeatherCache {
    var value: WeatherNow? = null
    var fetchedAt: Long = 0L
}

private fun glyphFor(code: Int): String = when (code) {
    0, 1 -> "☀︎"
    2, 3 -> "⛅︎"
    45, 48 -> "≋"
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "☂︎"
    71, 73, 75, 77, 85, 86 -> "❄︎"
    95, 96, 99 -> "⚡︎"
    else -> "☁︎"
}

private suspend fun fetchWeather(): WeatherNow? = withContext(Dispatchers.IO) {
    try {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=32.8072&longitude=129.8421" +
                "&current=temperature_2m,weather_code&timezone=Asia%2FTokyo"
        )
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 3500
        connection.readTimeout = 3500
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        val current = JSONObject(body).getJSONObject("current")
        val temp = current.getDouble("temperature_2m").roundToInt()
        val code = current.getInt("weather_code")
        WeatherNow(temp, glyphFor(code))
    } catch (t: Throwable) {
        null
    }
}

@Composable
fun rememberWeather(): WeatherNow? {
    val state = produceState(initialValue = WeatherCache.value) {
        val fresh = System.currentTimeMillis() - WeatherCache.fetchedAt < 30 * 60 * 1000L
        if (!fresh || WeatherCache.value == null) {
            val fetched = fetchWeather()
            if (fetched != null) {
                WeatherCache.value = fetched
                WeatherCache.fetchedAt = System.currentTimeMillis()
            }
        }
        value = WeatherCache.value
        while (true) {
            delay(30 * 60 * 1000L)
            val fetched = fetchWeather()
            if (fetched != null) {
                WeatherCache.value = fetched
                WeatherCache.fetchedAt = System.currentTimeMillis()
                value = fetched
            }
        }
    }
    return state.value
}

/* ------------------------------------------------------------------------------------ */
/* DeviceInfo widget                                                                     */
/* ------------------------------------------------------------------------------------ */

@Composable
fun DeviceInfoWidget(model: DeviceModel, modifier: Modifier = Modifier) {
    Column(modifier) {
        CardSurface(
            color = UI.Card,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BatteryRing(
                    percent = model.batteryPercent,
                    charging = model.charging,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(Modifier.width(11.dp))
                Column {
                    Text(
                        text = "バッテリー ${model.batteryPercent}%",
                        style = TextStyle(
                            color = UI.Text,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "温度 ${String.format(Locale.US, "%.1f", model.temperatureC)}℃ ・ 空きRAM ${String.format(Locale.US, "%.1f", model.freeRamGb)}GB",
                        style = TextStyle(color = UI.TextDim, fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "DeviceInfo",
            style = TextStyle(color = UI.TextFaint, fontSize = 9.sp),
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
private fun BatteryRing(percent: Int, charging: Boolean, modifier: Modifier = Modifier) {
    val tint = when {
        charging -> Color(0xFF7DD3A0)
        percent <= 15 -> Color(0xFFFF7A7A)
        percent <= 40 -> Color(0xFFFFC46B)
        else -> Color(0xFF8AE0A8)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.5.dp.toPx()
            val inset = stroke / 2f
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke)
            )
            drawArc(
                color = tint,
                startAngle = -90f,
                sweepAngle = 360f * (percent.coerceIn(0, 100) / 100f),
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
                topLeft = Offset(inset, inset),
                size = Size(size.width - stroke, size.height - stroke)
            )
        }
        Text(
            text = if (charging) "⚡" else "${percent}",
            style = TextStyle(color = UI.Text, fontSize = if (charging) 13.sp else 10.sp, fontWeight = FontWeight.Bold)
        )
    }
}

/* ------------------------------------------------------------------------------------ */
/* Two-app widget                                                                        */
/* ------------------------------------------------------------------------------------ */

@Composable
fun TwoAppsWidget(apps: List<AppEntry>, icons: Map<String, ImageBitmap>, onOpen: (AppEntry) -> Unit, modifier: Modifier = Modifier) {
    CardSurface(
        color = UI.Card,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (entry in apps.take(2)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val icon = icons[entry.key]
                    if (icon != null) {
                        Image(
                            bitmap = icon,
                            contentDescription = entry.label,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp)),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(labelAccent(entry.label))
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = entry.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = UI.TextDim, fontSize = 9.sp)
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------------------ */
/* Flip stack widget                                                                     */
/* ------------------------------------------------------------------------------------ */

/**
 * Three cards in one 2x2 tile. Swiping up flips the top card away in 3D and brings the
 * next one forward; swiping down flips back.
 */
@Composable
fun StackWidget(
    model: DeviceModel,
    dock: List<AppEntry>,
    icons: Map<String, ImageBitmap>,
    modifier: Modifier = Modifier
) {
    val drag = remember { mutableFloatStateOf(0f) }
    val anim = remember { Animatable(0f) }
    var index by remember { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val progress = if (drag.floatValue != 0f) drag.floatValue * direction else anim.value
    val count = 3

    val cards = listOf<@Composable () -> Unit>(
        { SuggestCard(dock = dock, icons = icons) },
        { DateCard() },
        { SystemCard(model = model) }
    )

    Box(
        modifier
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { },
                    onDragEnd = {
                        val start = drag.floatValue
                        scope.launch {
                            if (start > 0.3f || start < -0.3f) {
                                direction = if (start > 0f) 1 else -1
                                anim.snapTo(if (start > 0f) start else -start)
                                anim.animateTo(1f, tween(190, easing = FastOutSlowInEasing))
                                index = (index + direction + count) % count
                                anim.snapTo(0f)
                            } else {
                                anim.snapTo(if (start > 0f) start else -start)
                                anim.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 600f))
                            }
                            drag.floatValue = 0f
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            anim.snapTo(if (drag.floatValue > 0f) drag.floatValue else -drag.floatValue)
                            anim.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 700f))
                            drag.floatValue = 0f
                        }
                    }
                ) { _, delta ->
                    drag.floatValue = (drag.floatValue + delta / 240f).coerceIn(-1f, 1f)
                    if (drag.floatValue > 0f) direction = 1 else if (drag.floatValue < 0f) direction = -1
                }
            }
    ) {
        // Drawn back to front. `depth` is the card's slot; `distance` its fractional position.
        for (depth in count - 1 downTo 1) {
            StackLayer(
                distance = depth - progress,
                content = cards[(index + depth) % count]
            )
        }
        if (progress < -0.001f) {
            // Flipping backwards: the previous card folds down from behind.
            StackLayer(
                distance = -1f - progress,
                content = cards[(index - 1 + count) % count]
            )
        }
        StackLayer(distance = -progress, content = cards[index])
    }
}

@Composable
private fun StackLayer(distance: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val shift = with(density) { 9.dp.toPx() }
    val clamped = distance.coerceIn(-1.2f, 2.2f)
    val scale = 1f - 0.05f * clamped
    val alpha = if (clamped < 0f) {
        (1f + clamped * 0.5f).coerceIn(0.1f, 1f)
    } else {
        (1f - 0.42f * clamped).coerceIn(0.1f, 1f)
    }
    val rotation = if (clamped < 0f) 82f * (-clamped) else 0f
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                translationY = clamped * shift
                rotationX = rotation
                cameraDistance = 14f * density.density
            }
    ) {
        content()
    }
}

@Composable
private fun CardBody(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    CardSurface(
        color = UI.CardSoft,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 13.dp, vertical = 11.dp),
            content = content
        )
    }
}

@Composable
private fun SuggestCard(dock: List<AppEntry>, icons: Map<String, ImageBitmap>) {
    CardBody {
        Text(
            text = "よく使うアプリ",
            style = TextStyle(color = UI.Text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (entry in dock.take(4)) {
                val icon = icons[entry.key]
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = entry.label,
                        modifier = Modifier.size(30.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(labelAccent(entry.label))
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "上下にスワイプで切り替え",
            style = TextStyle(color = UI.TextFaint, fontSize = 8.5.sp)
        )
    }
}

@Composable
private fun DateCard() {
    val today = LocalDate.now()
    val weekday = today.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, Locale.JAPANESE)
    val week = listOf("月", "火", "水", "木", "金", "土", "日")
    CardBody {
        Text(
            text = "今日",
            style = TextStyle(color = UI.TextDim, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "${today.monthValue}/${today.dayOfMonth}",
                style = TextStyle(color = UI.Text, fontSize = 26.sp, fontWeight = FontWeight.Light)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "($weekday)",
                style = TextStyle(color = UI.TextDim, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            )
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for ((i, label) in week.withIndex()) {
                val active = (i + 1) == today.dayOfWeek.value
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            color = if (active) UI.Text else UI.TextFaint,
                            fontSize = 8.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemCard(model: DeviceModel) {
    CardBody {
        Text(
            text = "システム",
            style = TextStyle(color = UI.TextDim, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        )
        Spacer(Modifier.height(9.dp))
        MeterRow(
            label = "メモリ",
            fraction = model.ramUsedPercent / 100f,
            caption = "${String.format(Locale.US, "%.1f", model.freeRamGb)}GB 空き"
        )
        Spacer(Modifier.height(9.dp))
        MeterRow(
            label = "ストレージ",
            fraction = model.storageUsedPercent / 100f,
            caption = "${String.format(Locale.US, "%.0f", model.storageFreeGb)}GB 空き"
        )
    }
}

@Composable
private fun MeterRow(label: String, fraction: Float, caption: String) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = TextStyle(color = UI.Text, fontSize = 9.5.sp, fontWeight = FontWeight.Medium)
            )
            Spacer(Modifier.weight(1f))
            Text(text = caption, style = TextStyle(color = UI.TextFaint, fontSize = 8.sp))
        }
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(Color(0xFF9AC7FF))
            )
        }
    }
}

/* ------------------------------------------------------------------------------------ */
/* Clock header                                                                          */
/* ------------------------------------------------------------------------------------ */

@Composable
fun ClockHeader(modifier: Modifier = Modifier) {
    val weather = rememberWeather()
    val now by produceState(initialValue = java.time.LocalDateTime.now()) {
        while (true) {
            value = java.time.LocalDateTime.now()
            delay(millisUntilNextMinute())
        }
    }
    val weekday = now.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, Locale.JAPANESE)
    Column(modifier.padding(start = 4.dp)) {
        Text(
            text = String.format(Locale.US, "%02d:%02d", now.hour, now.minute),
            style = TextStyle(
                color = Color(0xFFE9EEF5),
                fontSize = 62.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-2).sp,
                shadow = androidx.compose.ui.graphics.Shadow(Color(0x80000000), Offset(0f, 2f), 10f)
            )
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "${now.monthValue}月${now.dayOfMonth}日($weekday)",
                style = TextStyle(
                    color = UI.TextDim,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    shadow = androidx.compose.ui.graphics.Shadow(Color(0x80000000), Offset(0f, 1f), 6f)
                )
            )
            if (weather != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = weather.glyph,
                    style = TextStyle(color = UI.TextDim, fontSize = 12.sp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "${weather.temperature}°",
                    style = TextStyle(color = UI.TextDim, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                )
            }
        }
    }
}

private fun millisUntilNextMinute(): Long {
    val now = java.time.LocalDateTime.now()
    return 60_000L - (now.second * 1000L + now.nano / 1_000_000L) + 30L
}
