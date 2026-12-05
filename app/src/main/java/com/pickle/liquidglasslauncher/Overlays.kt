@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Consumes taps so a sheet behind the scrim does not close when tapped. */
fun Modifier.consumeTaps(): Modifier = this.pointerInput(Unit) {
    detectTapGestures { }
}

@Composable
private fun OverlayScrim(progress: Float, onTap: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f * progress.coerceIn(0f, 1f)))
            .pointerInput(Unit) {
                detectTapGestures { onTap() }
            }
    )
}

@Composable
private fun SheetContainer(
    progress: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val shift = with(androidx.compose.ui.platform.LocalDensity.current) { 260.dp.toPx() }
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .graphicsLayer {
                val p = progress.coerceIn(0f, 1f)
                alpha = p
                translationY = (1f - p) * shift
                scaleX = 0.84f + 0.16f * p
                scaleY = 0.84f + 0.16f * p
                rotationX = (1f - p) * -12f
                cameraDistance = 24f * density
                transformOrigin = TransformOrigin(0.5f, 1f)
            }
            .consumeTaps(),
        contentAlignment = Alignment.BottomCenter
    ) {
        content()
    }
}

// ---------------------------------------------------------------------------
// Control centre
// ---------------------------------------------------------------------------

@Composable
fun ControlCenterOverlay(
    model: LauncherModel,
    bridge: SystemBridge,
    visible: Boolean,
    onClose: () -> Unit,
    onOpenWallpaper: () -> Unit = { },
    onOpenPhysics: () -> Unit = { },
    onLock: () -> Unit = { }
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) progress.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 360f))
        else progress.animateTo(0f, tween(150))
    }
    if (progress.value <= 0.003f) return

    var wifiOn by remember { mutableStateOf(bridge.wifiEnabled()) }
    var rotationOn by remember { mutableStateOf(bridge.rotationEnabled()) }
    var bright by remember { mutableStateOf(bridge.brightness) }
    var volume by remember { mutableStateOf(bridge.volumeFraction()) }
    var torch by remember { mutableStateOf(bridge.torchOn) }

    LaunchedEffect(visible) {
        if (visible) {
            wifiOn = bridge.wifiEnabled()
            rotationOn = bridge.rotationEnabled()
            bright = bridge.brightness
            volume = bridge.volumeFraction()
            torch = bridge.torchOn
        }
    }

    val battery = rememberBattery()
    val freeMem = rememberFreeMemory(model)

    val ccShift = with(androidx.compose.ui.platform.LocalDensity.current) { 320.dp.toPx() }
    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value, onClose)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 4.dp, start = 14.dp, end = 14.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    alpha = p
                    translationY = -(1f - p) * ccShift
                    scaleX = 0.86f + 0.14f * p
                    scaleY = 0.86f + 0.14f * p
                    rotationX = (1f - p) * -10f
                    cameraDistance = 24f * density
                    transformOrigin = TransformOrigin(0.85f, 0f)
                }
                .consumeTaps()
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
                shape = RoundedCornerShape(36.dp),
                tint = Color(0xFF0A1622).copy(alpha = 0.30f),
                borderAlpha = 0.75f,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GlyphView(Glyph.Sliders, size = 17.dp, color = LG.Cyan)
                        Spacer(Modifier.width(8.dp))
                        Txt("コントロールセンター", size = 14.sp, weight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        GlassCircle(size = 30.dp, tint = Color.White.copy(alpha = 0.14f), onClick = onClose) {
                            GlyphView(Glyph.Close, size = 13.dp, color = LG.Text, stroke = 2.dp)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    val tiles: List<CcAction> = listOf(
                        CcAction(Glyph.Wifi, "Wi-Fi", wifiOn) {
                            bridge.openWifiPanel()
                            model.toast("Wi-Fiパネルを開きました")
                        },
                        CcAction(Glyph.Bluetooth, "Bluetooth", false) {
                            bridge.openBluetoothSettings()
                        },
                        CcAction(Glyph.Flash, "ライト", torch) {
                            bridge.toggleTorch()
                            torch = bridge.torchOn
                        },
                        CcAction(Glyph.Rotate, "回転", rotationOn) {
                            rotationOn = bridge.toggleRotation()
                        },
                        CcAction(Glyph.Airplane, "機内モード", false) {
                            bridge.openAirplaneSettings()
                        },
                        CcAction(Glyph.Wallpaper, "壁紙", false) {
                            onClose()
                            onOpenWallpaper()
                        },
                        CcAction(Glyph.Chip, "物理", false) {
                            onOpenPhysics()
                        },
                        CcAction(Glyph.Moon, "ロック", false) {
                            onLock()
                        }
                    )

                    // round glass buttons on the left, iOS-style vertical sliders on the right
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            val rows = (tiles.size + 3) / 4
                            for (row in 0 until rows) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    for (col in 0 until 4) {
                                        val entry = tiles.getOrNull(row * 4 + col)
                                        if (entry != null) {
                                            CcTile(
                                                glyph = entry.glyph,
                                                label = entry.label,
                                                on = entry.on,
                                                onClick = entry.action,
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                                if (row < rows - 1) Spacer(Modifier.height(8.dp))
                            }
                        }
                        GlassVSlider(
                            value = bright,
                            glyph = Glyph.Sun,
                            onChange = {
                                bright = it
                                bridge.applyBrightness(it)
                            },
                            modifier = Modifier.width(62.dp).height(196.dp)
                        )
                        GlassVSlider(
                            value = volume,
                            glyph = Glyph.Volume,
                            onChange = {
                                volume = it
                                bridge.setVolume(it)
                            },
                            modifier = Modifier.width(62.dp).height(196.dp)
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        GlyphView(Glyph.Battery, size = 15.dp, color = LG.Sub)
                        Spacer(Modifier.width(5.dp))
                        Txt(
                            if (battery.percent >= 0) "${battery.percent}%" + if (battery.charging) " ⚡" else "" else "—",
                            size = 12.sp,
                            color = LG.Sub
                        )
                        Spacer(Modifier.width(14.dp))
                        GlyphView(Glyph.Chip, size = 14.dp, color = LG.Sub)
                        Spacer(Modifier.width(5.dp))
                        Txt("空き $freeMem", size = 12.sp, color = LG.Sub)
                        Spacer(Modifier.weight(1f))
                        if (!bridge.canWriteSettings()) {
                            Txt("明るさ・回転の保存には設定権限が必要", size = 9.sp, color = LG.Faint)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Txt(
                        "Built with Pickle AI ・ Haze / JBox2D / AGSL",
                        size = 8.5.sp,
                        color = LG.Faint,
                        align = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

private class CcAction(
    val glyph: Glyph,
    val label: String,
    val on: Boolean,
    val action: () -> Unit
)

@Composable
private fun CcTile(
    glyph: Glyph,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (on) LG.Cyan.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.13f)
    val fg = if (on) Color(0xFF04212B) else LG.Text
    val press = rememberSpringFloat(1f)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column(
        modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlassCircle(
            size = 52.dp,
            tint = bg,
            borderAlpha = if (on) 0.9f else 0.5f,
            onClick = {
                // a real spring: pressed in, then flung back with overshoot
                press.bounce(pressed = 0.86f)
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onClick()
            }
        ) {
            Box(Modifier.graphicsLayer {
                val s = press.value
                scaleX = s
                scaleY = s
            }) {
                GlyphView(glyph, size = 22.dp, color = fg, stroke = 1.8.dp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Txt(label, size = 10.sp, color = LG.Sub, align = TextAlign.Center)
    }
}

/**
 * Horizontal frosted slider (brightness, volume).
 *
 * The fill follows the finger directly, while a separate knob rides on a real spring:
 * let go and it overshoots the value and settles — elastic, not linear.
 */
@Composable
fun GlassSlider(
    value: Float,
    glyph: Glyph,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val knob = rememberSpringFloat(value.coerceIn(0f, 1f))
    var dragging by remember { mutableStateOf(false) }

    LaunchedEffect(value, dragging) {
        if (!dragging) {
            knob.animateTo(
                value.coerceIn(0f, 1f),
                dampingRatio = 0.28f,
                stiffness = 480f
            )
        }
    }

    GlassSurface(
        modifier = modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(27.dp),
        tint = Color.White.copy(alpha = 0.10f),
        borderAlpha = 0.55f,
        ags = true,
        agsEnergy = 1.15f
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val trackWidth = maxWidth - 40.dp
            // fill
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(value.coerceIn(0.01f, 1f))
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.22f),
                                Color.White.copy(alpha = 0.45f)
                            )
                        )
                    )
            )
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlyphView(glyph, size = 19.dp, color = LG.Text, stroke = 1.7.dp)
                Spacer(Modifier.weight(1f))
                Txt("${(value * 100).toInt()}%", size = 11.sp, color = LG.Sub)
            }
            // spring knob
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = 20.dp + trackWidth * knob.value.coerceIn(0f, 1f) - 7.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.92f))
                    .graphicsLayer {
                        val stretch = 1f + (knob.velocity() / 9000f).coerceIn(-0.35f, 0.6f)
                        scaleX = stretch
                        scaleY = 1f / stretch.coerceAtLeast(0.6f)
                    }
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            if (size.width > 0) {
                                val v = (pos.x / size.width).coerceIn(0f, 1f)
                                knob.snap(v)
                                onValueChange(v)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                dragging = true
                                if (size.width > 0) {
                                    val v = (pos.x / size.width).coerceIn(0f, 1f)
                                    knob.snap(v)
                                    onValueChange(v)
                                }
                            },
                            onDragEnd = {
                                dragging = false
                                knob.animateTo(
                                    value.coerceIn(0f, 1f),
                                    dampingRatio = 0.26f,
                                    stiffness = 460f
                                )
                            },
                            onDragCancel = { dragging = false },
                            onDrag = { change, _ ->
                                change.consume()
                                if (size.width > 0) {
                                    val v = (change.position.x / size.width).coerceIn(0f, 1f)
                                    knob.snap(v)
                                    onValueChange(v)
                                }
                            }
                        )
                    }
            )
        }
    }
}

/**
 * An iOS-style vertical glass slider (brightness / volume in the control centre).
 * The fill follows the finger; a spring-driven knob stretches as it flies.
 */
@Composable
fun GlassVSlider(
    value: Float,
    glyph: Glyph,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val knob = rememberSpringFloat(value.coerceIn(0f, 1f))
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(value, dragging) {
        if (!dragging) knob.animateTo(value.coerceIn(0f, 1f), dampingRatio = 0.28f, stiffness = 480f)
    }
    val apply: (Float) -> Unit = { v ->
        val c = v.coerceIn(0f, 1f)
        knob.snap(c)
        onChange(c)
    }
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(31.dp),
        tint = Color.White.copy(alpha = 0.10f),
        borderAlpha = 0.55f,
        ags = true,
        agsEnergy = 1.15f
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val trackH = (maxHeight - 46.dp).coerceAtLeast(1.dp)
            // fill from the bottom
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(value.coerceIn(0f, 1f))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.46f),
                                Color.White.copy(alpha = 0.20f)
                            )
                        )
                    )
            )
            // spring knob
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 10.dp - trackH * knob.value.coerceIn(0f, 1f))
                    .size(width = 46.dp, height = 9.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White.copy(alpha = 0.94f))
                    .graphicsLayer {
                        val stretch = 1f + (knob.velocity() / 9000f).coerceIn(-0.3f, 0.5f)
                        scaleX = stretch
                        scaleY = 1f / stretch.coerceAtLeast(0.6f)
                    }
            )
            Column(
                Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GlyphView(glyph, size = 18.dp, color = LG.Text, stroke = 1.7.dp)
                Spacer(Modifier.height(4.dp))
                Txt("${(value * 100).toInt()}%", size = 10.sp, color = LG.Sub)
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { pos ->
                            if (size.height > 0) apply(1f - pos.y / size.height)
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                dragging = true
                                if (size.height > 0) apply(1f - pos.y / size.height)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                if (size.height > 0) apply(1f - change.position.y / size.height)
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false }
                        )
                    }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Spotlight
// ---------------------------------------------------------------------------
@Composable
fun SpotlightOverlay(
    model: LauncherModel,
    visible: Boolean,
    onClose: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(visible) {
        if (visible) {
            query = ""
            progress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 440f))
        } else {
            progress.animateTo(0f, tween(140))
        }
    }
    if (progress.value <= 0.003f) return

    val results = remember(query, model.apps) { model.search(query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            delay(160)
            try {
                focus.requestFocus()
            } catch (t: Throwable) {
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value, onClose)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    alpha = p
                    translationY = -(1f - p) * 56.dp.toPx()
                    scaleX = 0.86f + 0.14f * p
                    scaleY = 0.86f + 0.14f * p
                    rotationX = (1f - p) * -8f
                    cameraDistance = 24f * density
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .consumeTaps()
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                tint = Color(0xFF08131E).copy(alpha = 0.34f),
                borderAlpha = 0.8f,
                contentPadding = PaddingValues(14.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphView(Glyph.Search, size = 17.dp, color = LG.Cyan, stroke = 1.8.dp)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Txt("アプリを検索", size = 15.sp, color = LG.Faint)
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = LG.Text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(LG.Cyan),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focus)
                            )
                        }
                        if (query.isNotEmpty()) {
                            GlassCircle(size = 26.dp, tint = Color.White.copy(alpha = 0.16f), onClick = { query = "" }) {
                                GlyphView(Glyph.Close, size = 11.dp, color = LG.Text, stroke = 2.dp)
                            }
                        }
                    }

                    if (query.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        if (results.isEmpty()) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                                Txt("「$query」に一致するアプリはありません", size = 12.sp, color = LG.Sub)
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                                items(results, key = { it.pkg }) { app ->
                                    SpotlightRow(app = app, model = model, onClick = {
                                        onClose()
                                        model.launch(app.pkg)
                                    })
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Txt(
                            "アプリ名の一部を入力 / ${model.apps.size}個のアプリ",
                            size = 11.sp,
                            color = LG.Faint,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                        )
                        // quick row of most recent-ish apps
                        LazyRow(Modifier.fillMaxWidth()) {
                            items(model.apps.take(12), key = { it.pkg }) { app ->
                                Column(
                                    Modifier
                                        .padding(end = 12.dp)
                                        .width(60.dp)
                                        .pointerInput(app.pkg) {
                                            detectTapGestures {
                                                onClose()
                                                model.launch(app.pkg)
                                            }
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AppIcon(model = model, pkg = app.pkg, label = app.label, size = 46.dp)
                                    Spacer(Modifier.height(4.dp))
                                    Txt(app.label, size = 9.sp, color = LG.Sub, align = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightRow(app: AppEntry, model: LauncherModel, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(app.pkg) { detectTapGestures { onClick() } }
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(model = model, pkg = app.pkg, label = app.label, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Txt(app.label, size = 14.sp, color = LG.Text, weight = FontWeight.Medium)
            Txt(app.pkg, size = 9.sp, color = LG.Faint)
        }
        GlyphView(Glyph.ChevronRight, size = 13.dp, color = LG.Faint, stroke = 1.6.dp)
    }
}

// ---------------------------------------------------------------------------
// Folder
// ---------------------------------------------------------------------------

@Composable
fun FolderOverlay(
    model: LauncherModel,
    folder: HomeItem?,
    onClose: () -> Unit,
    onLaunch: (String) -> Unit
) {
    val progress = remember { Animatable(0f) }
    var shown by remember { mutableStateOf<HomeItem?>(null) }
    LaunchedEffect(folder?.id) {
        if (folder != null) {
            shown = folder
            progress.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = 360f))
        } else {
            progress.animateTo(0f, tween(150))
        }
    }
    if (folder == null && progress.value <= 0.003f) return
    val current = folder ?: shown ?: return
    val live = model.pages.flatten().firstOrNull { it.id == current.id } ?: current

    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value * 0.9f, onClose)
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 40.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    alpha = p
                    scaleX = 0.60f + 0.40f * p
                    scaleY = 0.60f + 0.40f * p
                    rotationX = (1f - p) * 16f
                    cameraDistance = 22f * density
                    transformOrigin = TransformOrigin(0.5f, 0.25f)
                }
                .consumeTaps(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),
                shape = RoundedCornerShape(38.dp),
                tint = Color(0xFF08131E).copy(alpha = 0.28f),
                borderAlpha = 0.8f,
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Txt(live.label, size = 20.sp, weight = FontWeight.SemiBold)
                        Spacer(Modifier.width(8.dp))
                        Txt("${live.items.size}", size = 11.sp, color = LG.Faint)
                        Spacer(Modifier.weight(1f))
                        GlassCircle(size = 28.dp, tint = Color.White.copy(alpha = 0.14f), onClick = onClose) {
                            GlyphView(Glyph.Close, size = 12.dp, color = LG.Text, stroke = 2.dp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Column(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                        val rows = (live.items.size + 3) / 4
                        for (r in 0 until rows) {
                            Row(Modifier.fillMaxWidth()) {
                                for (c in 0 until 4) {
                                    val child = live.items.getOrNull(r * 4 + c)
                                    Box(
                                        Modifier.weight(1f).padding(vertical = 6.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        if (child != null) {
                                            val scope = androidx.compose.runtime.rememberCoroutineScope()
                                            val scale = remember(child.pkg) {
                                                Animatable(1f)
                                            }
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier.pointerInput(child.pkg) {
                                                    detectTapGestures(
                                                        onTap = {
                                                            scope.launch {
                                                                scale.animateTo(0.84f, tween(60))
                                                                scale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 600f))
                                                            }
                                                            onLaunch(child.pkg)
                                                        }
                                                    )
                                                }
                                            ) {
                                                Box(
                                                    Modifier.graphicsLayer {
                                                        scaleX = scale.value
                                                        scaleY = scale.value
                                                    }
                                                ) {
                                                    AppIcon(model = model, pkg = child.pkg, label = child.label, size = 54.dp)
                                                }
                                                Spacer(Modifier.height(5.dp))
                                                Txt(child.label, size = 10.sp, color = LG.Text, align = TextAlign.Center, shadow = true)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Wallpaper picker
// ---------------------------------------------------------------------------

@Composable
fun WallpaperPickerOverlay(
    model: LauncherModel,
    visible: Boolean,
    onClose: () -> Unit,
    onPick: (String) -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) progress.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 400f))
        else progress.animateTo(0f, tween(150))
    }
    if (progress.value <= 0.003f) return

    val thumbs = remember {
        Wallpapers.presets.associate { preset ->
            preset.id to Wallpapers.thumbnail(preset.id, modelContext(model), 150, 280)
        }
    }

    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value, onClose)
        SheetContainer(progress.value) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                shape = RoundedCornerShape(34.dp),
                tint = Color(0xFF0A1622).copy(alpha = 0.32f),
                borderAlpha = 0.8f,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Txt("壁紙", size = 16.sp, weight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        GlassCircle(size = 30.dp, tint = Color.White.copy(alpha = 0.14f), onClick = onClose) {
                            GlyphView(Glyph.Close, size = 12.dp, color = LG.Text, stroke = 2.dp)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Txt("Liquid Glassがいちばん映える壁紙を選べます", size = 11.sp, color = LG.Sub)
                    Spacer(Modifier.height(12.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(Wallpapers.presets, key = { it.id }) { preset ->
                            val selected = preset.id == model.wallpaperId
                            Column(
                                Modifier.width(108.dp).pointerInput(preset.id) {
                                    detectTapGestures { onPick(preset.id) }
                                },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier
                                        .width(108.dp)
                                        .height(196.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                ) {
                                    val thumb = thumbs[preset.id]
                                    if (thumb != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = thumb,
                                            contentDescription = preset.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    }
                                    if (selected) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(22.dp))
                                                .background(LG.Cyan.copy(alpha = 0.10f))
                                        )
                                        Box(
                                            Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(LG.Cyan),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            GlyphView(Glyph.Check, size = 11.dp, color = Color(0xFF05222C), stroke = 2.4.dp)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(7.dp))
                                Txt(
                                    preset.name,
                                    size = 11.sp,
                                    color = if (selected) LG.Text else LG.Sub,
                                    weight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    align = TextAlign.Center
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Txt(
                        "「端末の壁紙」は読み取り権限がない場合、深海ブルーで表示されます",
                        size = 9.sp,
                        color = LG.Faint
                    )
                }
            }
        }
    }
}

private fun modelContext(model: LauncherModel): android.content.Context = model.context()

// ---------------------------------------------------------------------------
// Add-app picker
// ---------------------------------------------------------------------------

@Composable
fun AppPickerOverlay(
    model: LauncherModel,
    visible: Boolean,
    onClose: () -> Unit,
    onPick: (String) -> Unit
) {
    val progress = remember { Animatable(0f) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(visible) {
        if (visible) {
            query = ""
            progress.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 400f))
        } else progress.animateTo(0f, tween(150))
    }
    if (progress.value <= 0.003f) return

    val candidates = remember(query, model.apps, model.pages) {
        val onHome = model.pages.flatMap { page -> page.flatMap { listOf(it.pkg) + it.items.map { c -> c.pkg } } }.toSet()
        val q = query.trim().lowercase()
        model.apps.filter { app ->
            !onHome.contains(app.pkg) && (q.isEmpty() || app.label.lowercase().contains(q) || app.pkg.contains(q))
        }
    }

    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value, onClose)
        SheetContainer(progress.value) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                shape = RoundedCornerShape(34.dp),
                tint = Color(0xFF0A1622).copy(alpha = 0.32f),
                borderAlpha = 0.8f,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Txt("ホームに追加", size = 16.sp, weight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        GlassCircle(size = 30.dp, tint = Color.White.copy(alpha = 0.14f), onClick = onClose) {
                            GlyphView(Glyph.Close, size = 12.dp, color = LG.Text, stroke = 2.dp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(21.dp),
                        tint = Color.White.copy(alpha = 0.12f),
                        contentPadding = PaddingValues(horizontal = 14.dp)
                    ) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            GlyphView(Glyph.Search, size = 14.dp, color = LG.Sub, stroke = 1.6.dp)
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.weight(1f)) {
                                if (query.isEmpty()) Txt("アプリを検索", size = 12.sp, color = LG.Faint)
                                BasicTextField(
                                    value = query,
                                    onValueChange = { query = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = LG.Text, fontSize = 13.sp),
                                    cursorBrush = SolidColor(LG.Cyan),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (candidates.isEmpty()) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                            Txt("追加できるアプリがありません", size = 12.sp, color = LG.Sub)
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                            items(candidates, key = { it.pkg }) { app ->
                                SpotlightRow(app = app, model = model, onClick = {
                                    onPick(app.pkg)
                                    onClose()
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Context menu (long press an icon)
// ---------------------------------------------------------------------------

@Composable
fun ContextMenuOverlay(
    model: LauncherModel,
    item: HomeItem?,
    onDismiss: () -> Unit,
    onRemove: (HomeItem) -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(item?.id) {
        if (item != null) {
            progress.snapTo(0f)
            progress.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 420f))
        } else progress.animateTo(0f, tween(140))
    }
    if (item == null && progress.value <= 0.003f) return
    val target = item ?: return

    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value * 0.8f, onDismiss)
        SheetContainer(progress.value) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
                shape = RoundedCornerShape(30.dp),
                tint = Color(0xFF0A1622).copy(alpha = 0.34f),
                borderAlpha = 0.8f,
                contentPadding = PaddingValues(12.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (target.isFolder) {
                            FolderIcon(model = model, folder = target, size = 46.dp)
                        } else {
                            AppIcon(model = model, pkg = target.pkg, label = target.label, size = 46.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Txt(target.label, size = 15.sp, weight = FontWeight.SemiBold)
                            Txt(
                                if (target.isFolder) "${target.items.size}個のアプリ" else target.pkg,
                                size = 10.sp,
                                color = LG.Faint
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (!target.isFolder) {
                        MenuAction("アプリ情報", Glyph.Settings) {
                            model.openAppInfo(target.pkg)
                            onDismiss()
                        }
                        MenuAction("アンインストール", Glyph.Trash) {
                            model.uninstall(target.pkg)
                            onDismiss()
                        }
                    }
                    MenuAction("ホームから削除", Glyph.Minus) {
                        onRemove(target)
                    }
                    MenuAction("キャンセル", Glyph.Close) {
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuAction(label: String, glyph: Glyph, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .pointerInput(label) { detectTapGestures { onClick() } }
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphView(glyph, size = 16.dp, color = LG.Sub, stroke = 1.7.dp)
        Spacer(Modifier.width(12.dp))
        Txt(label, size = 14.sp, color = LG.Text)
    }
}

// ---------------------------------------------------------------------------
// Guide
// ---------------------------------------------------------------------------

@Composable
fun LauncherGuideOverlay(
    model: LauncherModel,
    bridge: SystemBridge,
    visible: Boolean,
    onClose: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 380f))
        else progress.animateTo(0f, tween(150))
    }
    if (progress.value <= 0.003f) return

    Box(Modifier.fillMaxSize()) {
        OverlayScrim(progress.value, onClose)
        Column(
            Modifier
                .fillMaxSize()
                .padding(20.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    alpha = p
                    scaleX = 0.9f + 0.1f * p
                    scaleY = 0.9f + 0.1f * p
                }
                .consumeTaps(),
            verticalArrangement = Arrangement.Center
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(34.dp),
                tint = Color(0xFF08131E).copy(alpha = 0.36f),
                borderAlpha = 0.85f,
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlyphView(Glyph.Sparkle, size = 22.dp, color = LG.Cyan)
                        Spacer(Modifier.width(8.dp))
                        Txt("Liquid Glass へようこそ", size = 18.sp, weight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    GuideLine("標準ホームに設定", "下のボタンから「Liquid Glass」を選ぶと、電源を入れたときのホームになります。")
                    GuideLine("コントロールセンター", "画面右上の端を下にスワイプ、またはウィジェットのスライダーボタン。")
                    GuideLine("検索", "下の「検索」ピルをタップ、またはホームの空きを下にスワイプ。")
                    GuideLine("編集", "アイコンを長押しでジグルモード。ドラッグで並べ替え、アイコンに重ねるとフォルダ。")
                    GuideLine("物理モード", "ホームを振るかコントロールセンターの「物理」で、アイコンが重力で落ちて跳ね回ります。弾いて遊べます。")
                    GuideLine("壁紙", "ホームの空きを長押しで壁紙を切り替え。")
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassSurface(
                            modifier = Modifier.weight(1f).height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            tint = LG.Cyan.copy(alpha = 0.75f),
                            borderAlpha = 0.9f,
                            onClick = {
                                if (!bridge.openHomeSettings()) model.toast("ホーム設定を開けませんでした")
                            }
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Txt("標準ホームに設定", size = 13.sp, color = Color(0xFF04212B), weight = FontWeight.SemiBold)
                            }
                        }
                        GlassSurface(
                            modifier = Modifier.width(92.dp).height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                            tint = Color.White.copy(alpha = 0.14f),
                            onClick = onClose
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Txt("OK", size = 13.sp, color = LG.Text, weight = FontWeight.Medium)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Txt(
                        "Built with Pickle AI ・ Haze / JBox2D / AGSL",
                        size = 9.sp,
                        color = LG.Faint,
                        align = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideLine(title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Box(
            Modifier
                .padding(top = 5.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(LG.Cyan.copy(alpha = 0.8f))
        )
        Spacer(Modifier.width(9.dp))
        Column {
            Txt(title, size = 12.sp, weight = FontWeight.SemiBold, color = LG.Text)
            Txt(body, size = 10.5.sp, color = LG.Sub, maxLines = 3)
        }
    }
}
