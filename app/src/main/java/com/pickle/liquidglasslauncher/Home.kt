@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val COLS = 4
private const val ROWS = 4
private const val PER_PAGE = COLS * ROWS

private data class LaunchTarget(
    val entry: AppEntry,
    val icon: ImageBitmap?,
    val center: Offset,
    val sidePx: Float
)

/** The whole launcher: wallpaper, clock, widgets, app pages, search and the app drawer. */
@Composable
fun HomeScreen(repo: AppRepo, settings: LauncherSettings, homeTick: Int) {
    val context = LocalContext.current
    val apps = repo.apps
    val pageCount = remember(apps.size) { max(1, (apps.size + PER_PAGE - 1) / PER_PAGE) }
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val model = rememberDeviceModel()
    val dock = remember(apps.size) { pickDock(apps.toList()) }
    var drawerOpen by remember { mutableStateOf(false) }
    var pickingWallpaper by remember { mutableStateOf(false) }
    var launching by remember { mutableStateOf<LaunchTarget?>(null) }

    // Pressing Home while already here returns to the first page and closes anything open.
    LaunchedEffect(homeTick) {
        if (homeTick > 0) {
            drawerOpen = false
            pickingWallpaper = false
            pagerState.scrollToPage(0)
        }
    }
    LaunchedEffect(pageCount) {
        if (pagerState.currentPage > pageCount - 1) pagerState.scrollToPage(pageCount - 1)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(UI.Background)) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.toInt().coerceAtLeast(2)
        val heightPx = with(density) { maxHeight.toPx() }.toInt().coerceAtLeast(2)
        var wallpaper by remember { mutableStateOf<ImageBitmap?>(null) }

        LaunchedEffect(settings.wallpaper, widthPx, heightPx) {
            val style = settings.wallpaper
            wallpaper = withContext(Dispatchers.Default) {
                // Half resolution: gradients look identical once scaled, at a quarter of the memory.
                renderWallpaper(context, style, widthPx / 2, heightPx / 2)
            }
        }

        Box(Modifier.fillMaxSize()) {
            // The backdrop.
            Crossfade(targetState = wallpaper, animationSpec = tween(320), label = "wallpaper") { bitmap ->
                if (bitmap == null) {
                    Box(Modifier.fillMaxSize().background(UI.Background))
                } else {
                    Box(Modifier.fillMaxSize()) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0x3D000000), Color(0x12000000), Color(0x66000000))
                                    )
                                )
                        )
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                ClockHeader()
                Spacer(Modifier.height(16.dp))

                // 2-column widget row: flip stack on the left, DeviceInfo + two apps on the right.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(168.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StackWidget(
                        model = model,
                        dock = dock,
                        icons = repo.icons,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DeviceInfoWidget(model = model, modifier = Modifier.fillMaxWidth())
                        TwoAppsWidget(
                            apps = dock.take(2),
                            icons = repo.icons,
                            onOpen = repo::open,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .homeGestures(
                            onLongPress = { if (!drawerOpen) pickingWallpaper = true },
                            onSwipeUp = { if (!drawerOpen) drawerOpen = true }
                        ),
                    beyondBoundsPageCount = 1
                ) { page ->
                    AppGridPage(
                        apps = apps,
                        icons = repo.icons,
                        start = page * PER_PAGE,
                        onOpen = { entry, center, side ->
                            launching = LaunchTarget(entry, repo.icons[entry.key], center, side)
                        }
                    )
                }

                PageDots(current = pagerState.currentPage, count = pageCount)
                Spacer(Modifier.height(6.dp))
                SearchBar(onClick = { drawerOpen = true })
                Spacer(Modifier.height(14.dp))
                Dock(
                    dock = dock,
                    icons = repo.icons,
                    onOpen = { entry, center, side ->
                        launching = LaunchTarget(entry, repo.icons[entry.key], center, side)
                    }
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        if (drawerOpen) {
            AppDrawer(
                apps = apps,
                icons = repo.icons,
                onOpen = { entry ->
                    drawerOpen = false
                    repo.open(entry)
                },
                onClose = { drawerOpen = false }
            )
        }

        if (pickingWallpaper) {
            WallpaperPicker(settings = settings, onClose = { pickingWallpaper = false })
        }

        launching?.let { target ->
            LaunchZoom(
                target = target,
                onFinished = {
                    repo.open(target.entry)
                    launching = null
                }
            )
        }
    }
}

/* ------------------------------------------------------------------------------------ */
/* Gestures                                                                              */
/* ------------------------------------------------------------------------------------ */

/**
 * Long press on empty space opens the wallpaper picker, swiping up opens the app drawer.
 * Neither consumes the first touch event, so taps on icons and the pager's own swipe keep
 * working; the pager consumes horizontal drags first and both detectors stand down.
 */
private fun Modifier.homeGestures(onLongPress: () -> Unit, onSwipeUp: () -> Unit): Modifier = this
    .pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var longPressed = false
            try {
                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed || change.isConsumed) break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                }
            } catch (timeout: PointerEventTimeoutCancellationException) {
                longPressed = true
            }
            if (longPressed) {
                down.consume()
                onLongPress()
            }
        }
    }
    .pointerInput(Unit) {
        var travel = 0f
        detectVerticalDragGestures(
            onDragStart = { travel = 0f },
            onDragEnd = {
                if (travel < -60f) onSwipeUp()
                travel = 0f
            },
            onDragCancel = { travel = 0f }
        ) { change, dragAmount ->
            if (!change.isConsumed) {
                travel += dragAmount
                change.consume()
            }
        }
    }

/* ------------------------------------------------------------------------------------ */
/* App grid                                                                              */
/* ------------------------------------------------------------------------------------ */

@Composable
private fun AppGridPage(
    apps: List<AppEntry>,
    icons: Map<String, ImageBitmap>,
    start: Int,
    onOpen: (AppEntry, Offset, Float) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        for (row in 0 until ROWS) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top
            ) {
                for (col in 0 until COLS) {
                    val index = start + row * COLS + col
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        val entry = apps.getOrNull(index)
                        if (entry != null) {
                            AppIcon(
                                entry = entry,
                                icon = icons[entry.key],
                                onClick = { center, side -> onOpen(entry, center, side) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppIcon(
    entry: AppEntry,
    icon: ImageBitmap?,
    onClick: (Offset, Float) -> Unit,
    size: Dp = 54.dp,
    showLabel: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    var center by remember { mutableStateOf(Offset.Zero) }
    var sidePx by remember { mutableFloatStateOf(0f) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .pressScale(interaction)
            .onGloballyPositioned { coords ->
                val position = coords.positionInRoot()
                center = Offset(position.x + coords.size.width / 2f, position.y + coords.size.height / 2f)
                sidePx = coords.size.width.toFloat()
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null) { onClick(center, sidePx) }
            .padding(vertical = 3.dp, horizontal = 2.dp)
            .width(74.dp)
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = entry.label,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Fit
            )
        } else {
            PlaceholderIcon(entry.label, size)
        }
        if (showLabel) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = entry.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    color = UI.Text,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    shadow = Shadow(Color(0xCC000000), Offset(0f, 1f), 4f)
                )
            )
        }
    }
}

@Composable
private fun PlaceholderIcon(label: String, size: Dp) {
    val accent = labelAccent(label)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.55f)))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.take(1).uppercase(Locale.getDefault()),
            style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}

/* ------------------------------------------------------------------------------------ */
/* Page dots, search bar, dock                                                           */
/* ------------------------------------------------------------------------------------ */

@Composable
private fun PageDots(current: Int, count: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count) {
            val active = i == current
            val dotWidth by animateDpAsState(
                targetValue = if (active) 17.dp else 6.dp,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
                label = "dot"
            )
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .height(6.dp)
                    .width(dotWidth)
                    .clip(CircleShape)
                    .background(if (active) Color.White else Color.White.copy(alpha = 0.34f))
            )
        }
    }
}

@Composable
private fun SearchBar(onClick: () -> Unit) {
    CardSurface(
        shape = RoundedCornerShape(26.dp),
        color = UI.Card,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MagnifierGlyph(UI.TextDim, Modifier.size(15.dp))
            Spacer(Modifier.width(11.dp))
            Text(
                text = "アプリを検索",
                style = TextStyle(color = UI.TextDim, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            )
        }
    }
}

@Composable
private fun MagnifierGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.7.dp.toPx()
        val r = size.minDimension * 0.34f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(color = color, radius = r, center = center, style = Stroke(width = stroke))
        drawLine(
            color = color,
            start = Offset(center.x + r * 0.72f, center.y + r * 0.72f),
            end = Offset(size.width * 0.94f, size.height * 0.94f),
            strokeWidth = stroke
        )
    }
}

@Composable
private fun Dock(
    dock: List<AppEntry>,
    icons: Map<String, ImageBitmap>,
    onOpen: (AppEntry, Offset, Float) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (entry in dock) {
            AppIcon(
                entry = entry,
                icon = icons[entry.key],
                onClick = { center, side -> onOpen(entry, center, side) },
                size = 54.dp,
                showLabel = false
            )
        }
    }
}

/* ------------------------------------------------------------------------------------ */
/* App drawer (swipe up from the home screen)                                            */
/* ------------------------------------------------------------------------------------ */

@Composable
private fun AppDrawer(
    apps: List<AppEntry>,
    icons: Map<String, ImageBitmap>,
    onOpen: (AppEntry) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var dragY by remember { mutableFloatStateOf(0f) }
    val slide = remember { Animatable(1f) }
    val results = remember(query, apps.size) {
        val q = query.trim()
        if (q.isEmpty()) apps else apps.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) {
        slide.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
    }

    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = (slide.value * size.height) + dragY }
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(Color(0xFF0D1117))
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragY = 0f },
                        onDragEnd = {
                            if (dragY > 70f) onClose()
                            dragY = 0f
                        },
                        onDragCancel = { dragY = 0f }
                    ) { _, delta ->
                        dragY = (dragY + delta).coerceAtLeast(0f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f))
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .border(0.8.dp, UI.Hairline, RoundedCornerShape(24.dp))
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MagnifierGlyph(UI.TextDim, Modifier.size(15.dp))
            Spacer(Modifier.width(11.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "アプリを検索",
                        style = TextStyle(color = UI.TextFaint, fontSize = 14.5.sp)
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = UI.Text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(UI.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let(onOpen) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                )
            }
            if (query.isNotEmpty()) {
                Text(
                    text = "消す",
                    style = TextStyle(color = UI.TextDim, fontSize = 11.5.sp),
                    modifier = Modifier.clickable {
                        query = ""
                        keyboard?.hide()
                    }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLS),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 24.dp)
        ) {
            items(results, key = { it.key }) { entry ->
                Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    AppIcon(
                        entry = entry,
                        icon = icons[entry.key],
                        onClick = { _, _ -> onOpen(entry) }
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------------------------ */
/* Launch zoom                                                                           */
/* ------------------------------------------------------------------------------------ */

@Composable
private fun LaunchZoom(target: LaunchTarget, onFinished: () -> Unit) {
    val anim = remember { Animatable(0f) }
    val density = LocalDensity.current
    LaunchedEffect(target) {
        anim.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
        onFinished()
    }
    val progress = anim.value
    val side = with(density) { target.sidePx.toDp() }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(UI.Background.copy(alpha = progress * 0.5f))
        )
        Box(
            Modifier
                .offset {
                    IntOffset(
                        (target.center.x - target.sidePx / 2f).roundToInt(),
                        (target.center.y - target.sidePx / 2f).roundToInt()
                    )
                }
                .size(side)
                .graphicsLayer {
                    scaleX = 1f + progress * 11f
                    scaleY = 1f + progress * 11f
                    alpha = 1f - progress * 0.7f
                }
        ) {
            val icon = target.icon
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(labelAccent(target.entry.label))
                )
            }
        }
    }
}

/* ------------------------------------------------------------------------------------ */
/* Wallpaper picker                                                                      */
/* ------------------------------------------------------------------------------------ */

@Composable
private fun WallpaperPicker(settings: LauncherSettings, onClose: () -> Unit) {
    val context = LocalContext.current
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    val styles = remember { WallpaperStyle.values().toList() }
    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        for (style in styles) {
            if (thumbs.containsKey(style.id)) continue
            val bitmap = withContext(Dispatchers.Default) { renderWallpaper(context, style, 180, 320) }
            thumbs[style.id] = bitmap
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x8C000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose
                )
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .systemBarsPadding()
                .padding(16.dp)
        ) {
            CardSurface(color = UI.Card, shape = RoundedCornerShape(28.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        text = "壁紙",
                        style = TextStyle(color = UI.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (style in styles) {
                            val selected = settings.wallpaper == style
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(78.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(
                                            width = if (selected) 2.dp else 0.7.dp,
                                            color = if (selected) UI.Accent else UI.Hairline,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            settings.chooseWallpaper(style)
                                            onClose()
                                        }
                                ) {
                                    val thumb = thumbs[style.id]
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb,
                                            contentDescription = style.label,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    text = style.label,
                                    style = TextStyle(
                                        color = if (selected) UI.Text else UI.TextFaint,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "ホームの空きスペースを長押しすると、いつでもここを開けます。",
                        style = TextStyle(color = UI.TextFaint, fontSize = 10.sp)
                    )
                }
            }
        }
    }
}
