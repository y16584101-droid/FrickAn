@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Root-pixel bounds of a home icon, captured so the launch zoom starts from it. */
private class CellBounds {
    var cx = 0f
    var cy = 0f
    var side = 0f
}

@Composable
fun LauncherScreen(model: LauncherModel, bridge: SystemBridge) {
    val glint = remember { mutableFloatStateOf(0.52f) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val hazeState = remember { HazeState() }
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screenW = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenH = with(density) { configuration.screenHeightDp.dp.toPx() }

    LaunchedEffect(model.wallpaperId) {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(720)
        val h = dm.heightPixels.coerceAtLeast(1280)
        val set = withContext(kotlinx.coroutines.Dispatchers.Default) {
            Wallpapers.build(context, model.wallpaperId, w, h)
        }
        model.wallpaper = set
        if (set == null) model.toast("壁紙を読み込めませんでした")
    }

    val wallpaper = model.wallpaper
    val backdrop = remember(wallpaper) {
        val w = wallpaper
        if (w?.blurred != null) GlassBackdrop(w.blurred, w.scaleX, w.scaleY) else null
    }

    var editMode by remember { mutableStateOf(false) }
    var spotlight by remember { mutableStateOf(false) }
    var controlCenter by remember { mutableStateOf(false) }
    var folderOpen by remember { mutableStateOf<HomeItem?>(null) }
    var menuItem by remember { mutableStateOf<HomeItem?>(null) }
    var appPicker by remember { mutableStateOf(false) }
    var wallpaperPicker by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(model.consumeGuideFlag()) }
    var physicsMode by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(true) }
    var islandOpen by remember { mutableStateOf(false) }
    var launchFx by remember { mutableStateOf<LaunchFx?>(null) }
    var resumeTick by remember { mutableIntStateOf(0) }

    val battery = rememberBattery()
    val now = rememberNow()
    val freeMem = rememberFreeMemory(model)

    // page 0 = Today View, 1..N = home pages, last = App Library
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { model.pages.size + 2 })

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }.collect { value ->
            glint.floatValue = ((0.15f + value * 0.31f) % 1f).coerceIn(0f, 1f)
        }
    }

    // Returning from an app: the springboard gathers itself from the outside in.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!locked) resumeTick++
    }
    LaunchedEffect(model.ready) {
        if (model.ready) {
            delay(220)
            resumeTick++
        }
    }

    // Launch zoom: expand from the icon, then hand over to the real activity.
    LaunchedEffect(launchFx) {
        val f = launchFx ?: return@LaunchedEffect
        delay(160)
        model.launch(f.pkg, f.scaleRect())
        delay(170)
        launchFx = null
    }

    val anyOverlay = controlCenter || spotlight || folderOpen != null || menuItem != null ||
        appPicker || wallpaperPicker || showGuide || physicsMode
    val homeDepth = rememberSpringFloat(0f)
    LaunchedEffect(anyOverlay) {
        homeDepth.animateTo(
            if (anyOverlay) 1f else 0f,
            dampingRatio = 0.5f,
            stiffness = 360f
        )
    }
    // Rounded so the blurred chrome only recomposes a handful of times, never per frame.
    val blurStep = remember {
        derivedStateOf { ((homeDepth.value * 16f) / 5f).roundToInt() * 5f }
    }

    CompositionLocalProvider(
        LocalGlassBackdrop provides backdrop,
        LocalHazeState provides hazeState,
        LocalGlint provides glint
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF02070D))
                .glintTracker(glint)
        ) {
            // wallpaper — declared as the Haze source, so glass panes blur the live backdrop
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (hazeSupported) Modifier.haze(hazeState) else Modifier)
            ) {
                if (wallpaper != null) {
                    Image(
                        bitmap = wallpaper.full,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
            if (wallpaper != null) {
                WallpaperShimmer(accent = wallpaper.accent, id = wallpaper.id)
            }

            // ---- home chrome (recedes and blurs behind any overlay) ----------------
            if (!locked) Column(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val d = homeDepth.value
                        scaleX = 1f - 0.06f * d
                        scaleY = 1f - 0.06f * d
                        translationY = 12.dp.toPx() * d
                        alpha = 1f - 0.18f * d
                    }
                    .then(
                        if (android.os.Build.VERSION.SDK_INT >= 31)
                            Modifier.blur(blurStep.value.dp, BlurredEdgeTreatment.Unbounded)
                        else Modifier
                    )
            ) {
                Spacer(Modifier.height(42.dp))
                TopWidget(
                    model = model,
                    battery = battery,
                    onControlCenter = { controlCenter = true },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(4.dp))
                Box(Modifier.weight(1f)) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondBoundsPageCount = 1
                    ) { page ->
                        when {
                            page == 0 -> Box(
                                Modifier.fillMaxSize().pageDepth(pagerState, page)
                            ) {
                                TodayView(
                                    model = model,
                                    now = now,
                                    battery = battery,
                                    freeMem = freeMem,
                                    onLaunch = { pkg -> model.launch(pkg) },
                                    onPhysics = { physicsMode = true },
                                    onWallpaper = { wallpaperPicker = true },
                                    onControlCenter = { controlCenter = true }
                                )
                            }
                            page <= model.pages.size -> HomePage(
                                model = model,
                                pageIndex = page - 1,
                                pagerState = pagerState,
                                pagerPage = page,
                                gatherTrigger = resumeTick,
                                editMode = editMode,
                                onTap = { item, cx, cy, side ->
                                    if (item.isFolder) {
                                        folderOpen = item
                                    } else {
                                        launchFx = LaunchFx(item.pkg, item.label, cx, cy, side)
                                    }
                                },
                                onLongPress = { item ->
                                    menuItem = item
                                    editMode = true
                                },
                                onEmptyLongPress = { wallpaperPicker = true },
                                onRemove = { item -> model.removeFromHome(item) },
                                onSwipeDown = { spotlight = true }
                            )
                            else -> Box(
                                Modifier.fillMaxSize().pageDepth(pagerState, page)
                            ) {
                                AppLibraryPage(model = model, onLaunch = { pkg -> model.launch(pkg) })
                            }
                        }
                    }
                }
                StretchyPageIndicator(
                    count = model.pages.size + 2,
                    pagerState = pagerState,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                )
                if (editMode) {
                    EditToolbar(
                        onWallpaper = { wallpaperPicker = true },
                        onAddApp = { appPicker = true },
                        onDone = { editMode = false },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SearchPill(onClick = { spotlight = true }, modifier = Modifier.width(150.dp))
                        Spacer(Modifier.width(8.dp))
                        PhysicsPill(onClick = { physicsMode = true })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Dock(
                    model = model,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onLaunch = { item, cx, cy, side ->
                        if (!item.isFolder) launchFx = LaunchFx(item.pkg, item.label, cx, cy, side)
                        else unit()
                    }
                )
                Spacer(Modifier.height(26.dp))
            }

            // ---- lock screen (under the status bar, above the springboard) ---------
            LockScreenOverlay(
                visible = locked,
                now = now,
                battery = battery,
                freeMem = freeMem,
                bridge = bridge,
                topInset = 42.dp,
                onUnlocked = {
                    locked = false
                    resumeTick++
                }
            )

            // ---- own status bar, island and home bar ------------------------------
            IOSStatusBar(
                now = now,
                battery = battery,
                onTap = {
                    locked = true
                    islandOpen = false
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
            DynamicIsland(
                now = now,
                battery = battery,
                freeMem = freeMem,
                expanded = islandOpen,
                onToggle = { islandOpen = !islandOpen },
                onLock = {
                    islandOpen = false
                    locked = true
                },
                onPhysics = {
                    islandOpen = false
                    physicsMode = true
                },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp)
            )
            HomeBar(
                modifier = Modifier.align(Alignment.BottomCenter),
                activeAlpha = if (physicsMode) 0.5f else 0.9f
            )

            // top-right pull-down handle for the control centre
            ControlCenterHandle(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 42.dp),
                onOpen = { controlCenter = true }
            )

            // overlays
            ControlCenterOverlay(
                model = model,
                bridge = bridge,
                visible = controlCenter,
                onClose = { controlCenter = false },
                onOpenWallpaper = { wallpaperPicker = true },
                onOpenPhysics = {
                    controlCenter = false
                    physicsMode = true
                },
                onLock = {
                    controlCenter = false
                    locked = true
                }
            )
            SpotlightOverlay(
                model = model,
                visible = spotlight,
                onClose = { spotlight = false }
            )
            FolderOverlay(
                model = model,
                folder = folderOpen,
                onClose = { folderOpen = null },
                onLaunch = { pkg ->
                    folderOpen = null
                    model.launch(pkg)
                }
            )
            WallpaperPickerOverlay(
                model = model,
                visible = wallpaperPicker,
                onClose = { wallpaperPicker = false },
                onPick = { id ->
                    model.chooseWallpaper(id)
                    wallpaperPicker = false
                    if (id == "device") showGuide = true
                }
            )
            AppPickerOverlay(
                model = model,
                visible = appPicker,
                onClose = { appPicker = false },
                onPick = { pkg -> model.addToFirstFreeSlot(pkg) }
            )
            ContextMenuOverlay(
                model = model,
                item = menuItem,
                onDismiss = { menuItem = null },
                onRemove = { item ->
                    model.removeFromHome(item)
                    menuItem = null
                }
            )
            LauncherGuideOverlay(
                model = model,
                bridge = bridge,
                visible = showGuide && !locked,
                onClose = { showGuide = false }
            )

            // ---- real rigid-body playground (JBox2D) -------------------------------
            ShakeListener(enabled = !physicsMode && !showGuide && !locked) { physicsMode = true }
            PhysicsPlaygroundOverlay(
                model = model,
                items = model.pages.getOrNull(
                    (pagerState.currentPage - 1).coerceIn(0, (model.pages.size - 1).coerceAtLeast(0))
                ).orEmpty(),
                visible = physicsMode,
                onClose = { physicsMode = false }
            )

            // ---- launch zoom ----------------------------------------
            LaunchZoomOverlay(fx = launchFx, model = model, screenW = screenW, screenH = screenH)        }
    }
}

private fun unit() {}

/** Feeds finger position into the shared glint state (draw-phase only, no recomposition). */
private fun Modifier.glintTracker(glint: androidx.compose.runtime.MutableFloatState): Modifier =
    this.then(
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val pos = event.changes.lastOrNull()?.position
                    if (pos != null && size.width > 0 && size.height > 0) {
                        glint.floatValue = ((pos.x / size.width) * 0.68f + (pos.y / size.height) * 0.32f)
                            .coerceIn(0f, 1f)
                    }
                }
            }
        }
    )

/**
 * 3D depth while swiping: the page tilts away from the finger, shrinks behind the current
 * page, floats a little and fades — the parallax that makes a pager feel like a carousel
 * of glass panes instead of a slideshow.
 */
private fun Modifier.pageDepth(pagerState: PagerState, page: Int): Modifier = this.graphicsLayer {
    val off = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
    val a = kotlin.math.abs(off)
    cameraDistance = 20f * density
    rotationY = off * 9f
    translationX = off * 30.dp.toPx()
    translationY = a * 14.dp.toPx()
    scaleX = 1f - a * 0.13f
    scaleY = 1f - a * 0.13f
    alpha = (1f - a * 0.55f).coerceIn(0f, 1f)
}

@Composable
private fun HomePage(
    model: LauncherModel,
    pageIndex: Int,
    pagerState: PagerState,
    pagerPage: Int,
    gatherTrigger: Int,
    editMode: Boolean,
    onTap: (HomeItem, Float, Float, Float) -> Unit,
    onLongPress: (HomeItem) -> Unit,
    onEmptyLongPress: () -> Unit,
    onRemove: (HomeItem) -> Unit,
    onSwipeDown: () -> Unit
) {
    val items = model.pages.getOrNull(pageIndex).orEmpty()
    var dragIndex by remember(pageIndex) { mutableStateOf(-1) }
    var dragOffset by remember(pageIndex) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var folderTarget by remember(pageIndex) { mutableStateOf(-1) }
    val haptics = LocalHapticFeedback.current
    var swipeY by remember { mutableStateOf(0f) }
    val pressIndex = remember { mutableIntStateOf(-1) }
    val pressWave = rememberSpringFloat(0f)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
            .pageDepth(pagerState, pagerPage)
    ) {
        val cols = 4
        val cellW = maxWidth / cols
        val cellH = minOf(cellW * 1.24f, maxHeight / 6f)
        val cellWPx = with(LocalDensity.current) { cellW.toPx() }
        val cellHPx = with(LocalDensity.current) { cellH.toPx() }

        val hoverIndex = if (dragIndex >= 0) {
            val colShift = (dragOffset.x / cellWPx).roundToInt()
            val rowShift = (dragOffset.y / cellHPx).roundToInt()
            (dragIndex + colShift + rowShift * cols).coerceIn(0, (items.size - 1).coerceAtLeast(0))
        } else -1

        LaunchedEffect(hoverIndex, dragIndex, items.size) {
            folderTarget = -1
            if (dragIndex >= 0 && hoverIndex >= 0 && hoverIndex != dragIndex && items.getOrNull(hoverIndex) != null) {
                delay(620)
                folderTarget = hoverIndex
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }

        Column(Modifier.fillMaxSize()) {
            val rows = (items.size + cols - 1) / cols
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth().height(cellH)) {
                    for (c in 0 until cols) {
                        val idx = r * cols + c
                        Box(
                            Modifier.weight(1f).fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            val item = items.getOrNull(idx)
                            if (item != null) {
                                AppCell(
                                    model = model,
                                    item = item,
                                    index = idx,
                                    pageIndex = pageIndex,
                                    pagerState = pagerState,
                                    pagerPage = pagerPage,
                                    gatherTrigger = gatherTrigger,
                                    pressIndex = pressIndex,
                                    pressWave = pressWave,
                                    editMode = editMode,
                                    isDragging = dragIndex == idx,
                                    dragOffset = if (dragIndex == idx) dragOffset else androidx.compose.ui.geometry.Offset.Zero,
                                    isHoverTarget = hoverIndex == idx && dragIndex != idx,
                                    isFolderTarget = folderTarget == idx,
                                    onTap = onTap,
                                    onLongPress = { onLongPress(item) },
                                    onRemove = { onRemove(item) },
                                    onDragStart = {
                                        dragIndex = idx
                                        dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                    },
                                    onDrag = { dragOffset += it },
                                    onDragEnd = {
                                        val target = hoverIndex
                                        if (target >= 0 && target != idx) {
                                            val targetItem = items.getOrNull(target)
                                            if (targetItem != null && target == folderTarget) {
                                                model.makeFolder(pageIndex, target, item)
                                            } else {
                                                model.moveItem(pageIndex, idx, target)
                                            }
                                        }
                                        dragIndex = -1
                                        dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                        folderTarget = -1
                                    },
                                    onDragCancel = {
                                        dragIndex = -1
                                        dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                        folderTarget = -1
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (dragIndex >= 0) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GlassSurface(
                        shape = RoundedCornerShape(20.dp),
                        tint = Color.Black.copy(alpha = 0.22f),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Txt(
                            if (folderTarget >= 0) "離すとフォルダを作成"
                            else "アイコンに重ねるとフォルダ / 空きに離すと並べ替え",
                            size = 11.sp,
                            color = LG.Text
                        )
                    }
                }
            }

            // empty area: long press for wallpaper, swipe down for Spotlight
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .combinedClickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        onClick = { },
                        onLongClick = onEmptyLongPress
                    )
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { swipeY = 0f },
                            onDragEnd = {
                                if (swipeY > 90f) onSwipeDown()
                                swipeY = 0f
                            },
                            onDragCancel = { swipeY = 0f },
                            onDrag = { change, amount ->
                                change.consume()
                                swipeY += amount.y
                            }
                        )
                    }
            )
        }
    }
}

@Composable
private fun AppCell(
    model: LauncherModel,
    item: HomeItem,
    index: Int,
    pageIndex: Int,
    pagerState: PagerState,
    pagerPage: Int,
    gatherTrigger: Int,
    pressIndex: MutableIntState,
    pressWave: SpringFloat,
    editMode: Boolean,
    isDragging: Boolean,
    dragOffset: androidx.compose.ui.geometry.Offset,
    isHoverTarget: Boolean,
    isFolderTarget: Boolean,
    onTap: (HomeItem, Float, Float, Float) -> Unit,
    onLongPress: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val tapScale = rememberSpringFloat(1f)
    val gather = rememberSpringFloat(0f)
    val bounds = remember { CellBounds() }
    val draggingNow = androidx.compose.runtime.rememberUpdatedState(isDragging)
    val jiggle = rememberInfiniteTransition(label = "jiggle")
    val rot by jiggle.animateFloat(
        initialValue = -2.6f,
        targetValue = 2.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 150 + (index % 4) * 26, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset((index * 47) % 420)
        ),
        label = "rot"
    )

    // The springboard gather: on unlock / return from an app the icon snaps far outside
    // its slot (and bigger), then springs home with a stagger, overshooting into place.
    LaunchedEffect(gatherTrigger) {
        if (gatherTrigger <= 0) return@LaunchedEffect
        gather.snap(1f)
        delay((index % 8) * 26L)
        gather.animateTo(0f, velocity = -0.4f, dampingRatio = 0.5f, stiffness = 300f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                bounds.cx = b.center.x
                bounds.cy = b.center.y
                bounds.side = minOf(b.width, b.height).coerceAtLeast(1f)
            }
            .offset { if (isDragging) IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) else IntOffset.Zero }
            .zIndex(if (isDragging) 30f else 0f)
            .graphicsLayer {
                val off = (pagerState.currentPage - pagerPage) + pagerState.currentPageOffsetFraction
                val wave = off * (1f + (index % 4) * 0.16f)
                val a = kotlin.math.abs(wave)
                val g = gather.value
                val press = pressWave.value
                val pi = pressIndex.value

                var pushX = 0f
                var pushY = 0f
                var pushScale = 1f
                if (pi >= 0 && pi != index) {
                    val dc = (index % 4) - (pi % 4)
                    val dr = (index / 4) - (pi / 4)
                    val dist = kotlin.math.sqrt((dc * dc + dr * dr).toFloat())
                    val fall = (1f - dist / 2.1f).coerceAtLeast(0f)
                    if (fall > 0f) {
                        pushX = dc * fall * 11.dp.toPx() * press
                        pushY = dr * fall * 11.dp.toPx() * press
                        pushScale = 1f - fall * 0.055f * press
                    }
                }
                val dirX = ((index % 4) - 1.5f) / 1.5f
                val dirY = ((index / 4) - 1.8f) / 2.2f

                cameraDistance = 22f * density
                translationX = (-wave * 34.dp.toPx()) + dirX * g * 250.dp.toPx() + pushX
                translationY = (a * 20.dp.toPx()) + dirY * g * 250.dp.toPx() + pushY
                rotationY = wave * -11f
                rotationZ = if (editMode && !isDragging) rot else wave * 3.2f
                val s = when {
                    isDragging -> 1.14f
                    isFolderTarget -> 1.12f
                    isHoverTarget -> 1.06f
                    else -> tapScale.value * pushScale * (1f + g * 0.9f) * (1f - a * 0.06f)
                }
                scaleX = s
                scaleY = s
                alpha = if (isDragging) 0.92f
                else ((1f - a * 0.25f) * (1f - g * 0.5f)).coerceIn(0f, 1f)
            }
            .pointerInput(item.id, editMode) {
                if (editMode) {
                    detectTapGestures(onTap = { if (!draggingNow.value) onTap(item, bounds.cx, bounds.cy, bounds.side) })
                }
            }
            .pointerInput(item.id, editMode) {
                if (editMode) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onDragStart()
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount)
                        },
                        onDragEnd = { onDragEnd() },
                        onDragCancel = { onDragCancel() }
                    )
                } else {
                    detectTapGestures(
                        onPress = {
                            pressIndex.value = index
                            tapScale.pressDown(0.76f)
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                pressWave.animateTo(
                                    1f,
                                    velocity = 10f,
                                    dampingRatio = 0.55f,
                                    stiffness = 950f
                                )
                            }
                            val released = tryAwaitRelease()
                            if (released) tapScale.popUp(10f) else tapScale.settle()
                            scope.launch {
                                pressWave.animateTo(0f, dampingRatio = 0.42f, stiffness = 620f)
                            }
                        },
                        onTap = {
                            // a beat of the pop before the zoom + activity hand-off
                            scope.launch {
                                delay(35)
                                onTap(item, bounds.cx, bounds.cy, bounds.side)
                            }
                        },
                        onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress()
                        }
                    )
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            // the ripple that pushes the neighbours out from under the finger
            Box(
                Modifier
                    .size(58.dp)
                    .graphicsLayer {
                        val f = pressWave.value
                        val mine = if (pressIndex.value == index) 1f else 0f
                        scaleX = 1f + f * 1.5f
                        scaleY = 1f + f * 1.5f
                        alpha = (1f - f) * 0.30f * mine
                    }
                    .clip(CircleShape)
                    .background(LG.Cyan)
            )
            if (item.isFolder) {
                FolderIcon(model = model, folder = item, size = 58.dp)
            } else {
                AppIcon(model = model, pkg = item.pkg, label = item.label, size = 58.dp)
            }
            if (isFolderTarget) {
                Box(
                    Modifier
                        .size(66.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.6.dp, LG.Cyan, RoundedCornerShape(20.dp))
                        .background(LG.Cyan.copy(alpha = 0.16f))
                )
            }
            if (editMode && !isDragging) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset(x = (-4).dp, y = (-4).dp)
                ) {
                    RemoveBadge(onClick = onRemove)
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Txt(
            text = item.label,
            size = 11.sp,
            color = LG.Text,
            maxLines = 1,
            align = TextAlign.Center,
            shadow = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 1.dp)
        )
    }
}

@Composable
private fun RemoveBadge(onClick: () -> Unit) {
    Box(
        Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(Color(0xFF3A3F47).copy(alpha = 0.92f))
            .combinedClickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        GlyphView(Glyph.Minus, size = 12.dp, color = Color.White, stroke = 2.dp)
    }
}

/** 2×2 preview of a folder's contents inside a glass square. */
@Composable
fun FolderIcon(model: LauncherModel, folder: HomeItem, size: androidx.compose.ui.unit.Dp) {
    GlassSurface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(percent = 27),
        tint = Color.White.copy(alpha = 0.16f),
        borderAlpha = 0.5f
    ) {
        Box(Modifier.fillMaxSize().padding(size * 0.12f)) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (row in 0 until 2) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        for (col in 0 until 2) {
                            val child = folder.items.getOrNull(row * 2 + col)
                            if (child != null) {
                                AppIcon(
                                    model = model,
                                    pkg = child.pkg,
                                    label = child.label,
                                    size = size * 0.36f
                                )
                            } else {
                                Spacer(Modifier.size(size * 0.36f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditToolbar(
    onWallpaper: () -> Unit,
    onAddApp: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(24.dp),
        tint = Color.White.copy(alpha = 0.12f),
        contentPadding = PaddingValues(horizontal = 6.dp)
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ToolbarAction("壁紙", Glyph.Wallpaper, onWallpaper)
            ToolbarAction("アプリ", Glyph.Plus, onAddApp)
            ToolbarAction("完了", Glyph.Check, onDone)
        }
    }
}

@Composable
private fun ToolbarAction(label: String, glyph: Glyph, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlyphView(glyph, size = 15.dp, color = LG.Text, stroke = 1.6.dp)
        Spacer(Modifier.width(6.dp))
        Txt(label, size = 12.sp, color = LG.Text, weight = FontWeight.Medium)
    }
}

/** One-tap entry into the JBox2D playground, right beside the search pill. */
@Composable
private fun PhysicsPill(onClick: () -> Unit) {
    GlassSurface(
        modifier = Modifier.height(40.dp),
        shape = RoundedCornerShape(20.dp),
        tint = LG.Cyan.copy(alpha = 0.16f),
        borderAlpha = 0.7f,
        contentPadding = PaddingValues(horizontal = 14.dp),
        onClick = onClick
    ) {
        Row(
            Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            GlyphView(Glyph.Chip, size = 15.dp, color = LG.Cyan, stroke = 1.7.dp)
            Spacer(Modifier.width(6.dp))
            Txt("物理", size = 12.sp, color = LG.Text, weight = FontWeight.Medium)
        }
    }
}

/** Invisible pull-down strip at the top-right that opens the control centre. */
@Composable
private fun ControlCenterHandle(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    var dragY by remember { mutableStateOf(0f) }
    Box(
        modifier
            .size(width = 30.dp, height = 190.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragY = 0f },
                    onDragEnd = {
                        if (dragY > 40f) onOpen()
                        dragY = 0f
                    },
                    onDragCancel = { dragY = 0f },
                    onDrag = { change, amount ->
                        change.consume()
                        dragY += amount.y
                    }
                )
            }
    )
}
