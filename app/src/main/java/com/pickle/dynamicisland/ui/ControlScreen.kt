package com.pickle.dynamicisland.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pickle.dynamicisland.island.AlertKind
import com.pickle.dynamicisland.island.DynamicIsland
import com.pickle.dynamicisland.island.IslandController
import com.pickle.dynamicisland.island.IslandFeel
import com.pickle.dynamicisland.island.IslandMode
import com.pickle.dynamicisland.island.IslandSettings
import com.pickle.dynamicisland.island.IslandSettingsStore
import com.pickle.dynamicisland.island.IslandUiState
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

/** Horizontal padding of the settings screen (18dp each side), used by the preview's width cap. */
private const val PREVIEW_PAGE_PADDING_DP = 18f

@Composable
fun ControlScreen(
    accessibilityGranted: Boolean,
    listenerGranted: Boolean,
    batteryExempt: Boolean,
    islandRunning: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenListenerSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val context = LocalContext.current
    val state by IslandController.state.collectAsState()
    val settings by IslandSettingsStore.settings.collectAsState()
    val readyCount = listOf(accessibilityGranted, listenerGranted, batteryExempt).count { it }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF05060A), Color(0xFF0A0D16), Color(0xFF05060A))
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 26.dp, bottom = 42.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (islandRunning) ChargeGreen else Color.White.copy(alpha = 0.25f))
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = if (islandRunning) "常駐中 ・ 全アプリの上に表示" else "停止中",
                color = if (islandRunning) ChargeGreen else Color.White.copy(alpha = 0.45f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "準備 $readyCount/3",
                color = if (readyCount == 3) ChargeGreen else Color.White.copy(alpha = 0.45f),
                fontSize = 11.sp
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "PICKLE ISLAND",
            color = JiggingBlue,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Dynamic Island for Galaxy",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "ユーザー補助で常駐。パンチホールにジギングが座ります",
            color = Color.White.copy(alpha = 0.55f),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(16.dp))

        IslandPreview(state = state, settings = settings)
        Spacer(Modifier.height(7.dp))
        Text(
            text = "プレビューをタップ / 下に引っ張る / 上に弾く。点線の丸が本物のパンチホール",
            color = Color.White.copy(alpha = 0.36f),
            fontSize = 10.sp
        )

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onOpenAccessibilitySettings,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (accessibilityGranted) {
                    "ユーザー補助は有効（設定を開く）"
                } else {
                    "① ユーザー補助サービスを有効にする"
                },
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "有効にすると、ほかのアプリを開いていても常に上に残ります",
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 10.sp
        )

        Spacer(Modifier.height(20.dp))
        SectionTitle("セットアップ")
        Spacer(Modifier.height(2.dp))
        Text(
            text = "上から順に1タップで許可できます",
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(9.dp))

        PermissionRow(
            index = 1,
            title = "ユーザー補助サービス",
            description = "ステータスバーの上にもアイランドを重ねる（必須）",
            granted = accessibilityGranted,
            onOpen = onOpenAccessibilitySettings
        )
        PermissionRow(
            index = 2,
            title = "通知へのアクセス",
            description = "通知ポップアップ＋音楽セッションの読み取り",
            granted = listenerGranted,
            onOpen = onOpenListenerSettings
        )
        PermissionRow(
            index = 3,
            title = "バッテリー最適化の除外",
            description = "One UI に黙って止められないようにする",
            granted = batteryExempt,
            onOpen = onOpenBatterySettings
        )

        Spacer(Modifier.height(22.dp))
        SectionTitle("ライブアクティビティ")
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (listenerGranted) {
                "実際の音楽・通知に反応します。下は手動テスト"
            } else {
                "通知アクセスを許可すると、本物の音楽と通知に反応します"
            },
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(10.dp))

        val demos: List<Pair<String, () -> Unit>> = listOf(
            "🎵 音楽デモ" to { IslandController.startDemoMusic() },
            "🔔 通知" to { IslandController.simulateNotification() },
            "⚡ 充電" to { IslandController.simulateCharging() },
            "⏱ 90秒タイマー" to { IslandController.startTimer(90, "ピザ") },
            "🎙 録音風" to { IslandController.startRecordingDemo() },
            "📞 着信" to { IslandController.simulateCall() },
            "⏰ 時計タイマー" to { IslandController.simulateClockTimer() },
            "🧭 マップ案内" to { IslandController.simulateNavigation() },
            "↔️ 展開" to {
                if (state.mode == IslandMode.EXPANDED) IslandController.collapse()
                else IslandController.expand()
            },
            "🧹 リセット" to { IslandController.reset() }
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            demos.chunked(2).forEach { rowItems ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { item ->
                        OutlinedButton(
                            onClick = item.second,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(text = item.first, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionTitle("アニメーションの質感")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IslandFeel.entries.forEach { feel ->
                val selected = settings.feel == feel
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (selected) JiggingBlue.copy(alpha = 0.20f)
                            else Color.White.copy(alpha = 0.05f)
                        )
                        .border(
                            1.dp,
                            if (selected) JiggingBlue.copy(alpha = 0.7f)
                            else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(11.dp)
                        )
                        .clickable {
                            IslandSettingsStore.update(context) {
                                it.copy(
                                    feel = feel,
                                    dampingRatio = feel.dampingRatio,
                                    stiffness = feel.stiffness
                                )
                            }
                        }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = feel.label,
                        color = if (selected) JiggingBlue else Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionTitle("位置の微調整（0.5dpずつ）")
        Spacer(Modifier.height(2.dp))
        Text(
            text = "「−」「＋」で0.5dpずつ、長押しで連続。スライダーでも動きます。プレビューと画面上のアイランドに即反映",
            color = Color.White.copy(alpha = 0.4f),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(10.dp))

        FineRow(
            label = "X位置（左右）",
            value = settings.offsetX,
            range = -120f..120f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(offsetX = value) } }
        )
        FineRow(
            label = "Y位置（上からの距離）",
            value = settings.offsetY,
            range = -20f..80f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(offsetY = value) } }
        )

        Spacer(Modifier.height(14.dp))
        SectionTitle("サイズの微調整")
        Spacer(Modifier.height(10.dp))

        FineRow(
            label = "待機幅",
            value = settings.idleWidth,
            range = 90f..260f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(idleWidth = value) } }
        )
        FineRow(
            label = "待機高さ",
            value = settings.pillHeight,
            range = 26f..48f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(pillHeight = value) } }
        )
        FineRow(
            label = "角丸（展開時）",
            value = settings.cornerRadius,
            range = 12f..64f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(cornerRadius = value) } }
        )
        FineRow(
            label = "コンパクト時の幅",
            value = settings.compactWidth,
            range = 180f..330f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(compactWidth = value) } }
        )
        FineRow(
            label = "展開カードの幅（画面幅−24が上限）",
            value = settings.expandedWidth,
            range = 240f..480f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(expandedWidth = value) } }
        )
        FineRow(
            label = "展開カードの高さ（追加）",
            value = settings.cardExtraHeight,
            range = 0f..80f,
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(cardExtraHeight = value) } }
        )
        FineRow(
            label = "パンチホールの直径（目安）",
            value = settings.punchHoleDiameter,
            range = 8f..30f,
            onChange = {
                value -> IslandSettingsStore.update(context) { s -> s.copy(punchHoleDiameter = value) }
            }
        )

        Spacer(Modifier.height(14.dp))
        PlainSlider(
            label = "バウンス（柔らかさ）",
            value = settings.dampingRatio,
            range = 0.35f..1f,
            steps = 64,
            display = String.format(Locale.US, "%.2f", settings.dampingRatio),
            onChange = { value ->
                IslandSettingsStore.update(context) { it.copy(dampingRatio = value) }
            }
        )
        PlainSlider(
            label = "硬さ（スプリング）",
            value = settings.stiffness,
            range = 120f..900f,
            steps = 77,
            display = "${settings.stiffness.roundToInt()}",
            onChange = { value -> IslandSettingsStore.update(context) { it.copy(stiffness = value) } }
        )

        Spacer(Modifier.height(16.dp))
        ToggleRow("ピルにバッテリー％を出す", settings.showBattery) { value ->
            IslandSettingsStore.update(context) { it.copy(showBattery = value) }
        }
        ToggleRow("ジャケット画像を表示", settings.showAlbumArt) { value ->
            IslandSettingsStore.update(context) { it.copy(showAlbumArt = value) }
        }
        ToggleRow("光沢エッジ", settings.gloss) { value ->
            IslandSettingsStore.update(context) { it.copy(gloss = value) }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            text = "Pickle Island 2.4.1 ・ com.pickle.dynamicisland",
            color = Color.White.copy(alpha = 0.3f),
            fontSize = 10.sp
        )
    }
}

@Composable
private fun IslandPreview(state: IslandUiState, settings: IslandSettings) {
    val context = LocalContext.current
    val density = LocalDensity.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(410.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0B0E18), Color(0xFF05060A)))
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(28.dp))
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(IslandPurple.copy(alpha = 0.20f), Color.Transparent)
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("21:04", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text("5G  ▮▮▮  🔋", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        }

        // The mock punch hole: a fixed ring the island is aligned onto, exactly like the real phone.
        val pillCenterYdp = settings.offsetY + settings.pillHeight / 2f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
                val radius = with(density) { (settings.punchHoleDiameter / 2f).dp.toPx() }
                val centerY = with(density) { pillCenterYdp.dp.toPx() }
                drawCircle(
                    color = Color.Black,
                    radius = radius,
                    center = Offset(size.width / 2f, centerY)
                )
                drawCircle(
                    color = JiggingBlue.copy(alpha = 0.55f),
                    radius = radius,
                    center = Offset(size.width / 2f, centerY),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                    )
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(x = settings.offsetX.dp, y = settings.offsetY.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            DynamicIsland(
                state = state,
                settings = settings,
                maxCardWidthDp = LocalConfiguration.current.screenWidthDp - PREVIEW_PAGE_PADDING_DP * 2f,
                onTap = {
                    if (state.mode == IslandMode.ALERT &&
                        state.alertKind == AlertKind.NOTIFICATION
                    ) {
                        IslandController.openNotice(context)
                    } else {
                        IslandController.cycle()
                    }
                },
                onLongPress = { IslandController.expand() },
                onExpand = { IslandController.expand() },
                onCollapse = { IslandController.collapse() },
                onTogglePlay = { IslandController.togglePlayback(context) },
                onNext = { IslandController.next(context) },
                onPrevious = { IslandController.previous(context) },
                onStopTimer = { IslandController.stopTimer() },
                onStopRecording = { IslandController.stopRecording() },
                onOpenNotice = { IslandController.openNotice(context) },
                onDismissNotice = { IslandController.dismissNotice() },
                onSeek = { position ->
                    IslandController.seekRelative(
                        context,
                        position - IslandController.state.value.track.positionMs
                    )
                },
                onOpenNav = { IslandController.openNavigation(context) },
                onSelectActivity = { activity -> IslandController.focusOn(activity) }
            )
        }

        Text(
            text = when (state.mode) {
                IslandMode.COLLAPSED -> "待機"
                IslandMode.COMPACT -> "ライブ"
                IslandMode.EXPANDED -> "展開"
                IslandMode.ALERT -> "通知中"
            },
            color = Color.White.copy(alpha = 0.3f),
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp)
        )
    }
}

@Composable
private fun PermissionRow(
    index: Int,
    title: String,
    description: String,
    granted: Boolean,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 7.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(
                1.dp,
                if (granted) ChargeGreen.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f),
                RoundedCornerShape(14.dp)
            )
            .clickable { if (!granted) onOpen() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    if (granted) ChargeGreen.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.06f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (granted) "✓" else "$index",
                color = if (granted) ChargeGreen else Color.White.copy(alpha = 0.6f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = description,
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 10.sp
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (granted) "許可済み" else "許可",
            color = if (granted) ChargeGreen else JiggingBlue,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.9f),
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun snapToStep(value: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float {
    val snapped = (Math.round(value / step) * step)
    return snapped.coerceIn(range.start, range.endInclusive)
}

/** A geometry row with a slider and 0.5dp "−"/"＋" buttons that repeat while held. */
@Composable
private fun FineRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float = 0.5f,
    unit: String = "dp",
    onChange: (Float) -> Unit
) {
    val display = String.format(Locale.US, "%.1f%s", value, unit)
    val stepCount = (((range.endInclusive - range.start) / step).toInt() - 1).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
            Text(
                text = display,
                color = JiggingBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StepButton(text = "−") { onChange(snapToStep(value - step, range, step)) }
            Slider(
                value = value,
                onValueChange = { onChange(snapToStep(it, range, step)) },
                valueRange = range,
                steps = stepCount,
                modifier = Modifier.weight(1f)
            )
            StepButton(text = "＋") { onChange(snapToStep(value + step, range, step)) }
        }
    }
}

@Composable
private fun StepButton(text: String, onStep: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val currentStep by rememberUpdatedState(onStep)

    LaunchedEffect(pressed) {
        if (!pressed) return@LaunchedEffect
        delay(360L)
        while (true) {
            currentStep()
            delay(55L)
        }
    }

    Box(
        modifier = Modifier
            .size(width = 42.dp, height = 36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(JiggingBlue.copy(alpha = 0.10f))
            .border(1.dp, JiggingBlue.copy(alpha = 0.35f), RoundedCornerShape(11.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onStep
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = JiggingBlue,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PlainSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    display: String,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
            Text(
                text = display,
                color = JiggingBlue,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps
        )
    }
}
