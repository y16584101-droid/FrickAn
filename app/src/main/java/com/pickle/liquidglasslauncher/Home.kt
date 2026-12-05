@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.pickle.liquidglasslauncher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.BoxScope
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun LauncherScreen(model: LauncherModel, bridge: SystemBridge) {
    val glint = remember { mutableFloatStateOf(0.52f) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val hazeState = remember { HazeState() }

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

    val battery = rememberBattery()
    val pagerState = rememberPagerState(pageCount = { model.pages.size + 1 })

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }.collect { value ->
            glint.floatValue = (0.25f + value * 0.28f).coerceIn(0f, 1f)
        }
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
            // The drifting sheen stays outside the blur source: Haze then keeps a static
            // backdrop and does not have to re-blur the whole screen every animation frame.
            if (wallpaper != null) {
                WallpaperShimmer(accent = wallpaper.accent, id = wallpaper.id)
            }

            // home chrome
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                TopWidget(
                    model = model,
                    battery = battery,
                    onControlCenter = { controlCenter = true },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                Spacer(Modifier.height(6.dp))
                Box(Modifier.weight(1f)) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondBoundsPageCount = 1
                    ) { page ->
                        if (page < model.pages.size) {
                            HomePage(
                                model = model,
                                pageIndex = page,
                                editMode = editMode,
                                onTap = { item ->
                                    if (item.isFolder) folderOpen = item else model.launch(item.pkg)
                                },
                                onLongPress = { item ->
                                    menuItem = item
                                    editMode = true
                                },
                                onEmptyLongPress = { wallpaperPicker = true },
                                onRemove = { item -> model.removeFromHome(item) },
                                onSwipeDown = { spotlight = true }
                            )
                        } else {
                            AppLibraryPage(model = model, onLaunch = { pkg -> model.launch(pkg) })
                        }
                    }
                }
                PageIndicator(
                    count = model.pages.size + 1,
                    current = pagerState.currentPage,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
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
                        horizontalArrangement = Arrangement.Center
                    ) {
                        SearchPill(onClick = { spotlight = true }, modifier = Modifier.width(150.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Dock(model = model, modifier = Modifier.padding(horizontal = 16.dp))
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
                Spacer(Modifier.height(6.dp))
            }

            // top-right pull-down handle for the control centre
            ControlCenterHandle(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp),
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
                visible = showGuide,
                onClose = { showGuide = false }
            )

            // ---- real rigid-body playground (JBox2D) -------------------------
            ShakeListener(enabled = !physicsMode && !showGuide) { physicsMode = true }
            PhysicsPlaygroundOverlay(
                model = model,
                items = model.pages.getOrNull(
                    pagerState.currentPage.coerceIn(0, (model.pages.size - 1).coerceAtLeast(0))
                ).orEmpty(),
                visible = physicsMode,
                onClose = { physicsMode = false }
            )
        }
    }
}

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

@Composable
private fun HomePage(
    model: LauncherModel,
    pageIndex: Int,
    editMode: Boolean,
    onTap: (HomeItem) -> Unit,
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

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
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
                                    editMode = editMode,
                                    isDragging = dragIndex == idx,
                                    dragOffset = if (dragIndex == idx) dragOffset else androidx.compose.ui.geometry.Offset.Zero,
                                    isHoverTarget = hoverIndex == idx && dragIndex != idx,
                                    isFolderTarget = folderTarget == idx,
                                    onTap = { onTap(item) },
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

            // drag hint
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
    editMode: Boolean,
    isDragging: Boolean,
    dragOffset: androidx.compose.ui.geometry.Offset,
    isHoverTarget: Boolean,
    isFolderTarget: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (androidx.compose.ui.geometry.Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val tapScale = rememberSpringFloat(1f)
    val draggingNow = androidx.compose.runtime.rememberUpdatedState(isDragging)
    val jiggle = rememberInfiniteTransition(label = "jiggle")
    val rot by jiggle.animateFloat(
        initialValue = -2.3f,
        targetValue = 2.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 170 + (index % 4) * 24, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
            initialStartOffset = StartOffset((index * 47) % 420)
        ),
        label = "rot"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .offset { if (isDragging) IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) else IntOffset.Zero }
            .zIndex(if (isDragging) 30f else 0f)
            .graphicsLayer {
                rotationZ = if (editMode && !isDragging) rot else 0f
                val s = when {
                    isDragging -> 1.14f
                    isFolderTarget -> 1.12f
                    isHoverTarget -> 1.06f
                    else -> tapScale.value
                }
                scaleX = s
                scaleY = s
                alpha = if (isDragging) 0.92f else 1f
            }
            .pointerInput(item.id, editMode) {
                if (editMode) {
                    detectTapGestures(onTap = { if (!draggingNow.value) onTap() })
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
                        onTap = {
                            // wired to a real SpringAnimation: overshoot comes from damping, not keyframes
                            tapScale.bounce(pressed = 0.84f)
                            onTap()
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

/** Invisible pull-down strip at the top-right that opens the control centre. */
@Composable
private fun ControlCenterHandle(modifier: Modifier = Modifier, onOpen: () -> Unit) {
    var dragY by remember { mutableStateOf(0f) }
    Box(
        modifier
            .size(width = 28.dp, height = 140.dp)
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
