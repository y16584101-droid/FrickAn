package com.pickle.dynamicisland.island

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.pickle.dynamicisland.ui.ChargeGreen
import com.pickle.dynamicisland.ui.IslandCyan
import com.pickle.dynamicisland.ui.IslandGreen
import com.pickle.dynamicisland.ui.IslandPink
import com.pickle.dynamicisland.ui.IslandPurple
import com.pickle.dynamicisland.ui.JiggingBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * The island itself, Xiaomi Hyper Island style.
 *
 * While idle it is the same small pill as before.
 *
 * Open, it follows Xiaomi Hyper Island to the letter: with a **single** live activity the pill
 * itself flies out downward — no small pill is left on the punch hole, the surface morphs from the
 * pill's shape into the card and back into the pill on close. With **two or more** the main pill
 * stays on the punch hole (carrying the other activity) and a full-width card drops down beneath
 * it. Collapsed, the second activity lives in the round satellite pill on the right, so the first
 * one visibly moves aside and turns round when a new one arrives.
 *
 * The only thing that ever changes the window's size is the overlay service, once per state
 * change, *before* the animation starts — so the flight is perfectly smooth.
 *
 * In landscape the pill keeps its place at the top of the screen but drops its text (only the
 * state icon / app icon stays), and tapping it opens a wider, shallower card. Rotation is read
 * from the measured display, never from the Service's Configuration.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DynamicIsland(
    state: IslandUiState,
    settings: IslandSettings,
    modifier: Modifier = Modifier,
    onTap: () -> Unit = {},
    onLongPress: () -> Unit = {},
    onExpand: () -> Unit = {},
    onCollapse: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onStopTimer: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onOpenNotice: () -> Unit = {},
    onDismissNotice: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onOpenNav: () -> Unit = {},
    onSelectActivity: (IslandActivity) -> Unit = {},
    /** Only used by the in-app preview so the card never spills out of its mock screen. */
    maxCardWidthDp: Float? = null
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val previewMode = maxCardWidthDp != null
    val displaySpace by IslandDisplay.space.collectAsState()
    // A Service never receives a Configuration change, so the overlay publishes the real display
    // here and the island follows it. The in-app preview keeps using its own mock screen.
    val screenWidthDp = if (!previewMode && displaySpace.known) {
        displaySpace.screenWidthDp
    } else {
        configuration.screenWidthDp.toFloat()
    }
    val wide = if (!previewMode && displaySpace.known) {
        displaySpace.isLandscape
    } else {
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    val frameTime = rememberFrameTime(active = true)
    val now = rememberNow(
        active = state.hasTimer || state.isRecording || state.mode == IslandMode.EXPANDED
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        val availableWidthDp = maxWidth.value
        val expanded = state.mode == IslandMode.EXPANDED || state.mode == IslandMode.ALERT

        // Xiaomi Hyper Island: with one live item the pill itself flies out into the card and
        // leaves nothing on the punch hole. With two or more the pill stays up top and the card
        // drops beneath it.
        val secondary = state.secondaryActivity
        val focus = state.focusActivity
        val single = secondary == null
        // Open with two activities: the card shows the focused one, the pill keeps the other.
        val pillFocus = if (expanded && secondary != null) secondary else focus

        val cardWidthDp = IslandGeometry.cardWidthDp(screenWidthDp, settings, wide)
            .let { if (maxCardWidthDp != null) min(it, maxCardWidthDp) else it }
            .coerceAtLeast(200f)
        val cardContentHeightDp = IslandGeometry.cardHeightDp(state, wide) + settings.cardExtraHeight

        val compactWidthDp = minOf(settings.compactWidth, screenWidthDp - 12f)
        // The width the pill rests at: the card starts (and ends) as exactly this shape.
        val restingWidthDp = if (state.track.playing || state.hasTimer || state.isRecording) {
            compactWidthDp
        } else {
            settings.idleWidth
        }
        // Room for the round satellite pill on the right of the main pill.
        val satelliteZoneDp = if (secondary != null) {
            IslandGeometry.SATELLITE_GAP_DP + settings.pillHeight
        } else {
            0f
        }

        val pillTargetWidth = when {
            expanded && single -> restingWidthDp
            expanded -> settings.idleWidth
            state.mode == IslandMode.COMPACT -> compactWidthDp
            else -> settings.idleWidth
        }.coerceAtMost(availableWidthDp)

        val pillWidth = remember { Animatable(pillTargetWidth) }
        val pillHeight = remember { Animatable(settings.pillHeight) }
        val cardHeight = remember { Animatable(0f) }
        val cardContentScale = remember { Animatable(0.96f) }
        val cardContentAlpha = remember { Animatable(0f) }
        // Kept alive while the card shrinks so the drop-down never gets amputated mid-animation.
        var cardMounted by remember { mutableStateOf(expanded) }

        // No horizontal state at all: the island never moves left or right, not even by a dp.
        val dragY = remember { Animatable(0f) }
        val stretch = remember { Animatable(0f) }

        val sizeSpring = spring<Float>(
            dampingRatio = settings.dampingRatio,
            stiffness = settings.stiffness
        )

        // Air above the card. It always ends one pill-height below the punch hole, so the card
        // never sits on the camera; a single activity starts that journey from the pill's own
        // place at the top and visibly travels down while it swells into the card.
        val cardTopDp by animateFloatAsState(
            targetValue = if (single && !expanded) {
                0f
            } else {
                settings.pillHeight + IslandGeometry.GAP_DP
            },
            animationSpec = sizeSpring,
            label = "cardTop"
        )

        LaunchedEffect(pillTargetWidth, settings.pillHeight, settings.dampingRatio, settings.stiffness) {
            launch { pillWidth.animateTo(pillTargetWidth, sizeSpring) }
            launch { pillHeight.animateTo(settings.pillHeight, spring(dampingRatio = 0.76f, stiffness = 340f)) }
        }

        // The card grows from its own top edge, then its content fades and scales in one beat
        // later. With a single activity it starts life as the pill and shrinks back into it.
        LaunchedEffect(
            state.mode,
            cardContentHeightDp,
            single,
            settings.dampingRatio,
            settings.stiffness
        ) {
            if (expanded) {
                cardMounted = true
                if (single && cardHeight.value < settings.pillHeight) {
                    // The pill *is* the card at the start of the flight.
                    cardHeight.snapTo(settings.pillHeight)
                }
                launch { cardHeight.animateTo(cardContentHeightDp, sizeSpring) }
                launch {
                    delay(70L)
                    launch {
                        cardContentScale.animateTo(
                            1f,
                            spring(dampingRatio = 0.82f, stiffness = 360f)
                        )
                    }
                    cardContentAlpha.animateTo(
                        1f,
                        tween(durationMillis = 170, easing = FastOutSlowInEasing)
                    )
                }
            } else {
                cardContentAlpha.animateTo(0f, tween(durationMillis = 110))
                cardContentScale.animateTo(0.97f, tween(durationMillis = 110))
                cardHeight.animateTo(
                    if (single) settings.pillHeight else 0f,
                    spring(dampingRatio = 0.9f, stiffness = 560f)
                )
                cardMounted = false
            }
        }

        val accentTarget = when (state.alertKind) {
            AlertKind.CHARGING -> ChargeGreen
            AlertKind.NOTIFICATION -> IslandCyan
            AlertKind.CALL -> IslandPink
            AlertKind.TIMER -> IslandPurple
            AlertKind.MEDIA -> IslandCyan
            AlertKind.RECORDING -> IslandPink
            AlertKind.NONE -> if (state.charging) ChargeGreen else IslandCyan
        }
        val accent by animateColorAsState(
            targetValue = accentTarget,
            animationSpec = tween(durationMillis = 480),
            label = "islandAccent"
        )

        val dragLimitPx = with(density) { 120.dp.toPx() }
        val dragClampPx = with(density) { 10.dp.toPx() }
        val squishPx = with(density) { 620.dp.toPx() }
        val expandThresholdPx = with(density) { 54.dp.toPx() }
        val collapseThresholdPx = with(density) { 42.dp.toPx() }
        var rawPullY by remember { mutableFloatStateOf(0f) }

        // The pull-to-open gesture only exists while the island is a pill. When the card is open the
        // pointer node is not installed at all: a pointerInput node that merely returns eats the hit
        // test for the whole box it sits on, so the transparent gap between the pill and the card
        // would swallow taps that are meant for the "tap anywhere else to close" backdrop behind it.
        val dragModifier = if (state.mode == IslandMode.EXPANDED || state.mode == IslandMode.ALERT) {
            Modifier
        } else {
            Modifier.pointerInput(state.mode, expandThresholdPx) {
                detectDragGestures(
                onDragStart = {
                    rawPullY = 0f
                    scope.launch {
                        dragY.stop()
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    // Only the vertical pull exists. dragAmount.x is deliberately ignored.
                    rawPullY += dragAmount.y
                    val stretchTarget = (rawPullY / squishPx).coerceIn(-0.18f, 0.22f)
                    val nextY = (dragY.value + rubberDelta(dragY.value, dragAmount.y, dragLimitPx))
                        .coerceIn(-dragClampPx, dragClampPx)
                    scope.launch {
                        stretch.snapTo(stretchTarget)
                        dragY.snapTo(nextY)
                    }
                },
                onDragEnd = {
                    val pull = rawPullY
                    rawPullY = 0f
                    val shouldExpand = pull > expandThresholdPx
                    val shouldCollapse = pull < -collapseThresholdPx
                    scope.launch {
                        if (shouldExpand) onExpand()
                        if (shouldCollapse) onCollapse()
                        val spec = spring<Float>(dampingRatio = 0.48f, stiffness = 420f)
                        launch { dragY.animateTo(0f, spec) }
                        launch { stretch.animateTo(0f, spec) }
                    }
                },
                onDragCancel = {
                    rawPullY = 0f
                    scope.launch {
                        val spec = spring<Float>(dampingRatio = 0.48f, stiffness = 420f)
                        launch { dragY.animateTo(0f, spec) }
                        launch { stretch.animateTo(0f, spec) }
                    }
                }
                )
            }
        }

        val cardFloorDp = if (single) settings.pillHeight else 0f
        val cardVisible = cardMounted || expanded
        val drawnCardHeightDp =
            if (cardVisible) cardHeight.value.coerceAtLeast(cardFloorDp) else 0f
        val flightSpan = (cardContentHeightDp - settings.pillHeight).coerceAtLeast(1f)
        // 0 = still the small pill, 1 = the full card: width and corners follow the same beat.
        val flightProgress = if (single) {
            ((drawnCardHeightDp - settings.pillHeight) / flightSpan).coerceIn(0f, 1f)
        } else {
            1f
        }
        val drawnCardWidthDp = lerp(restingWidthDp, cardWidthDp, flightProgress)
        val drawnCardCornerDp = lerp(
            settings.pillHeight / 2f,
            IslandGeometry.CARD_CORNER_DP,
            flightProgress
        )

        val pillHidden = single && cardVisible
        // The pill is centred on the punch hole in every state, so the box keeps a satellite
        // zone of slack on both sides of it.
        val outerWidthDp = if (cardVisible) {
            maxOf(drawnCardWidthDp, pillWidth.value + satelliteZoneDp * 2f)
        } else {
            pillWidth.value + satelliteZoneDp * 2f
        }
        val outerHeightDp = if (cardVisible) cardTopDp + drawnCardHeightDp else pillHeight.value

        val pillMode = if (expanded) IslandMode.COLLAPSED else state.mode

        Box(
            modifier = Modifier
                .width(outerWidthDp.dp)
                .height(outerHeightDp.dp)
                .graphicsLayer {
                    translationX = 0f
                    translationY = dragY.value
                    val squish = stretch.value.coerceIn(-0.18f, 0.22f)
                    scaleX = 1f - squish * 0.35f
                    scaleY = 1f + squish * 0.55f
                    transformOrigin = TransformOrigin(0.5f, 0.32f)
                }
                .then(dragModifier),
            contentAlignment = Alignment.TopCenter
        ) {
            // ---- the small pill, and the round pill of the other activity beside it ---------
            // The pill is what stays put: it is centred on the punch hole in every state, and the
            // satellite grows out to its right, the way the reference clip does it.
            if (!pillHidden) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .width(pillWidth.value.dp)
                        .height(pillHeight.value.dp)
                        .combinedClickable(
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress()
                            },
                            onClick = onTap
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    IslandSurface(
                        state = state,
                        settings = settings,
                        cornerDp = pillHeight.value / 2f
                    )
                    Crossfade(
                        targetState = pillMode,
                        modifier = Modifier.fillMaxSize(),
                        animationSpec = tween(durationMillis = 200),
                        label = "islandPill"
                    ) { mode ->
                        if (wide) {
                            // Landscape: no words, but the state's own icon always stays.
                            LandscapePillContent(
                                state = state,
                                settings = settings,
                                frameTime = frameTime,
                                now = now.value,
                                accent = accent,
                                focus = pillFocus
                            )
                        } else {
                            when (mode) {
                                IslandMode.COMPACT -> CompactContent(
                                    state = state,
                                    settings = settings,
                                    frameTime = frameTime,
                                    now = now.value,
                                    focus = pillFocus,
                                    onStopTimer = onStopTimer,
                                    onStopRecording = onStopRecording
                                )
                                else -> CollapsedContent(
                                    state = state,
                                    frameTime = frameTime,
                                    now = now.value,
                                    focus = pillFocus
                                )
                            }
                        }
                    }
                }

                // Open, the other activity moves out of the round pill and into the main pill, the
                // way the reference clip does it: one pill on top, the card below.
                if (secondary != null && !expanded) {
                    val satelliteCenterDp = pillWidth.value / 2f +
                        IslandGeometry.SATELLITE_GAP_DP + settings.pillHeight / 2f
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(x = satelliteCenterDp.dp)
                    ) {
                        SatellitePill(
                            state = state,
                            settings = settings,
                            activity = secondary,
                            accent = accent,
                            frameTime = frameTime,
                            now = now.value,
                            diameter = settings.pillHeight.dp,
                            onClick = { onSelectActivity(secondary) }
                        )
                    }
                }
            }

            // ---- the drop-down card -------------------------------------------------------
            if (cardVisible) {
                Box(modifier = Modifier.offset(y = cardTopDp.dp)) {
                    IslandCard(
                        state = state,
                        settings = settings,
                        accent = accent,
                        frameTime = frameTime,
                        now = now.value,
                        wide = wide,
                        widthDp = drawnCardWidthDp,
                        cornerDp = drawnCardCornerDp,
                        animatedHeightDp = drawnCardHeightDp,
                        contentHeightDp = cardContentHeightDp,
                        contentAlpha = cardContentAlpha.value,
                        contentScale = cardContentScale.value,
                        onCollapse = onCollapse,
                        onTogglePlay = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onStopTimer = onStopTimer,
                        onStopRecording = onStopRecording,
                        onOpenNotice = onOpenNotice,
                        onDismissNotice = onDismissNotice,
                        onOpenNav = onOpenNav,
                        onSeek = onSeek
                    )
                }
            }
        }
    }
}

/**
 * The round pill that the *other* activity moves into once a second one appears, so the newest
 * keeps the main pill and nothing is lost. A tap hands the main pill over to this one.
 */
@Composable
private fun SatellitePill(
    state: IslandUiState,
    settings: IslandSettings,
    activity: IslandActivity,
    accent: Color,
    frameTime: State<Long>,
    now: Long,
    diameter: Dp,
    onClick: () -> Unit
) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 520f))
    }

    Box(
        modifier = Modifier
            .size(diameter)
            .graphicsLayer {
                alpha = appear.value.coerceIn(0f, 1f)
                scaleX = 0.55f + 0.45f * appear.value
                scaleY = 0.55f + 0.45f * appear.value
            }
            .clip(CircleShape)
            .background(Color.Black)
            .border(0.9.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when (activity) {
            IslandActivity.MEDIA -> if (settings.showAlbumArt && state.track.art != null) {
                ArtworkTile(art = state.track.art, size = diameter * 0.62f, corner = diameter * 0.2f)
            } else {
                LiveBars(
                    playing = state.track.playing,
                    frameTime = frameTime,
                    modifier = Modifier.width(diameter * 0.5f).height(diameter * 0.36f),
                    color = IslandGreen,
                    barCount = 3,
                    barWidth = 1.8.dp,
                    gap = 1.6.dp
                )
            }
            IslandActivity.TIMER -> TimerSatellite(
                progress = timerProgress(state, now),
                accent = IslandPurple,
                diameter = diameter * 0.62f
            )
            IslandActivity.NAV -> NavGlyph(color = accent, modifier = Modifier.size(diameter * 0.5f))
            IslandActivity.RECORDING -> RecordingDot(
                frameTime = frameTime,
                color = IslandPink,
                size = diameter * 0.3f
            )
            IslandActivity.NOTICE -> {
                val notice = state.notice
                if (notice != null) {
                    AppBadge(notice = notice, accent = accent, size = diameter * 0.58f, corner = diameter * 0.2f)
                } else {
                    BoltGlyph(color = accent, modifier = Modifier.size(diameter * 0.34f))
                }
            }
            IslandActivity.CHARGE -> BoltGlyph(
                color = ChargeGreen,
                modifier = Modifier.size(diameter * 0.38f)
            )
        }
    }
}

/** A tiny countdown ring for the satellite pill. */
@Composable
private fun TimerSatellite(progress: Float, accent: Color, diameter: Dp) {
    Canvas(modifier = Modifier.size(diameter)) {
        val stroke = size.minDimension * 0.16f
        drawArc(
            color = Color.White.copy(alpha = 0.16f),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            style = Stroke(width = stroke)
        )
        drawArc(
            color = accent,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

private fun timerProgress(state: IslandUiState, now: Long): Float {
    val total = state.timerTotalSeconds.coerceAtLeast(1)
    return (state.timerRemainingSeconds(now).toFloat() / total.toFloat()).coerceIn(0f, 1f)
}

/** A right-turn arrow: the navigation card's face. */
@Composable
private fun NavGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = Stroke(
            width = size.minDimension * 0.14f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val stem = Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.92f)
            lineTo(size.width * 0.30f, size.height * 0.45f)
            quadraticBezierTo(
                size.width * 0.30f,
                size.height * 0.22f,
                size.width * 0.52f,
                size.height * 0.22f
            )
            lineTo(size.width * 0.62f, size.height * 0.22f)
        }
        drawPath(stem, color = color, style = stroke)
        val head = Path().apply {
            moveTo(size.width * 0.60f, size.height * 0.06f)
            lineTo(size.width * 0.86f, size.height * 0.22f)
            lineTo(size.width * 0.60f, size.height * 0.38f)
            close()
        }
        drawPath(head, color = color)
    }
}

/** The black pill: shadow, body, charging level and rim. Never resizes the window. */
@Composable
private fun IslandSurface(
    state: IslandUiState,
    settings: IslandSettings,
    cornerDp: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val corner = min(cornerDp.dp.toPx(), h / 2f)

        // Soft stacked shadow, so the pill floats over any wallpaper.
        for (i in 3 downTo 1) {
            val grow = i * 2.2f.dp.toPx()
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.11f),
                topLeft = Offset(-grow, -grow + 3f.dp.toPx()),
                size = Size(w + grow * 2f, h + grow * 2f),
                cornerRadius = CornerRadius(corner + grow, corner + grow)
            )
        }

        drawRoundRect(
            color = Color.Black,
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner)
        )

        // Charging: green energy quietly fills the capsule from the bottom.
        if (state.charging && state.batteryPercent >= 0) {
            val level = (state.batteryPercent / 100f).coerceIn(0.08f, 1f)
            val pillPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f,
                        top = 0f,
                        right = w,
                        bottom = h,
                        topLeftCornerRadius = CornerRadius(corner, corner),
                        topRightCornerRadius = CornerRadius(corner, corner),
                        bottomRightCornerRadius = CornerRadius(corner, corner),
                        bottomLeftCornerRadius = CornerRadius(corner, corner)
                    )
                )
            }
            clipPath(pillPath) {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ChargeGreen.copy(alpha = 0.22f),
                            ChargeGreen.copy(alpha = 0.04f)
                        ),
                        startY = h * (1f - level),
                        endY = h
                    ),
                    topLeft = Offset(0f, h * (1f - level)),
                    size = Size(w, h * level)
                )
            }
        }

        if (settings.gloss) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.55f
                ),
                size = Size(w, h * 0.55f),
                cornerRadius = CornerRadius(corner, corner)
            )
        }

        // Hairline where the black meets the wallpaper.
        drawRoundRect(
            color = Color.White.copy(alpha = 0.06f),
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = 0.8f.dp.toPx())
        )
    }
}

/** The card face: same black, its own 28dp corners, shadow and a Xiaomi drag handle. */
@Composable
private fun CardSurface(
    state: IslandUiState,
    settings: IslandSettings,
    accent: Color,
    cornerDp: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val corner = min(cornerDp.dp.toPx(), h / 2f)
        // Fade the shadow in with the card, so a 0dp card does not leave a smudge under the pill.
        val shadowProgress = (h / 48f.dp.toPx()).coerceIn(0f, 1f)

        for (i in 3 downTo 1) {
            val grow = i * 2.0f.dp.toPx()
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.10f * shadowProgress),
                topLeft = Offset(-grow, -grow + 4f.dp.toPx()),
                size = Size(w + grow * 2f, h + grow * 2f),
                cornerRadius = CornerRadius(corner + grow, corner + grow)
            )
        }

        drawRoundRect(
            color = Color.Black,
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner)
        )

        if (settings.gloss) {
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                    startY = 0f,
                    endY = h * 0.5f
                ),
                size = Size(w, h * 0.5f),
                cornerRadius = CornerRadius(corner, corner)
            )
        }

        // A whisper of the accent rim while a notification is up.
        if (state.mode == IslandMode.ALERT && state.alertKind == AlertKind.NOTIFICATION) {
            drawRoundRect(
                color = accent.copy(alpha = 0.30f),
                size = Size(w, h),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = 1f.dp.toPx())
            )
        }

        drawRoundRect(
            color = Color.White.copy(alpha = 0.06f),
            size = Size(w, h),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = 0.8f.dp.toPx())
        )
    }
}

/** Keeps a frame-clock timestamp that only invalidates draw phases, never composition. */
@Composable
private fun rememberFrameTime(active: Boolean): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            withInfiniteAnimationFrameMillis { frameMillis ->
                time.longValue = frameMillis
            }
        }
    }
    return time
}

/** A 500ms wall clock for countdown and elapsed text. */
@Composable
private fun rememberNow(active: Boolean): State<Long> {
    val time = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            time.longValue = System.currentTimeMillis()
            delay(500L)
        }
    }
    return time
}

/** Rubber-band resistance: the further it is pulled, the harder it resists. */
private fun rubberDelta(current: Float, delta: Float, limit: Float): Float {
    val resistance = 1f / (1f + abs(current) / limit)
    return delta * resistance
}

// ---------------------------------------------------------------------------------------------
// Collapsed — ジギング always hugs the LEFT edge, the info sits on the right of the camera hole
// ---------------------------------------------------------------------------------------------

@Composable
private fun CollapsedContent(
    state: IslandUiState,
    frameTime: State<Long>,
    now: Long,
    focus: IslandActivity? = null
) {
    // The main pill shows the activity in charge; everything else moved to the round pill.
    val activity = focus ?: when {
        state.charging -> IslandActivity.CHARGE
        state.hasTimer -> IslandActivity.TIMER
        state.isRecording -> IslandActivity.RECORDING
        state.track.playing -> IslandActivity.MEDIA
        else -> null
    }
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The character never moves: it lives at the left end of the idle pill.
        JiggingFace(
            size = 21.dp,
            frameTime = frameTime,
            mood = when {
                state.charging -> JiggingMood.HAPPY
                state.track.playing -> JiggingMood.HAPPY
                else -> JiggingMood.IDLE
            }
        )
        Spacer(Modifier.width(6.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            // Notification dot sits right beside the info on the right side.
            if (state.notice != null && activity != IslandActivity.NOTICE) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.55f))
                )
                Spacer(Modifier.width(6.dp))
            }
            when (activity) {
                IslandActivity.CHARGE -> if (state.batteryPercent >= 0) {
                    ChargeChip(percent = state.batteryPercent)
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                IslandActivity.TIMER -> TimerText(
                    state = state,
                    now = now,
                    accent = Color.White,
                    fontSize = 11.sp
                )
                IslandActivity.RECORDING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    RecordingDot(frameTime = frameTime, color = IslandPink, size = 7.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = IslandController.formatDuration(state.recordingSeconds(now)),
                        color = IslandPink,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                IslandActivity.NAV -> NavChip(state = state, color = Color.White)
                IslandActivity.MEDIA -> LiveBars(
                    playing = state.track.playing,
                    frameTime = frameTime,
                    modifier = Modifier.width(16.dp).height(11.dp),
                    color = IslandGreen,
                    barCount = 3,
                    barWidth = 2.dp,
                    gap = 2.dp
                )
                IslandActivity.NOTICE, null -> Spacer(Modifier.width(1.dp))
            }
        }
    }
}

/** The tiny "next turn" chip the small pill wears while navigating. */
@Composable
private fun NavChip(state: IslandUiState, color: Color) {
    val nav = state.navigation ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        NavGlyph(color = color, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = nav.distance.ifBlank { nav.instruction },
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Landscape pill: words are gone, but the icon that tells you *what* is up stays — the app icon
 * for a notification, the artwork for music, the bolt and percentage while charging.
 */
@Composable
private fun LandscapePillContent(
    state: IslandUiState,
    settings: IslandSettings,
    frameTime: State<Long>,
    now: Long,
    accent: Color,
    focus: IslandActivity? = null
) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        JiggingFace(
            size = 21.dp,
            frameTime = frameTime,
            mood = when {
                state.charging -> JiggingMood.HAPPY
                state.track.playing -> JiggingMood.HAPPY
                else -> JiggingMood.IDLE
            }
        )
        Spacer(Modifier.width(6.dp))
        Spacer(Modifier.weight(1f))
        val notice = state.notice
        when (focus) {
            IslandActivity.MEDIA -> if (state.track.hasTrack && settings.showAlbumArt) {
                ArtworkTile(art = state.track.art, size = 18.dp, corner = 5.dp)
            } else {
                LiveBars(
                    playing = state.track.playing,
                    frameTime = frameTime,
                    modifier = Modifier.width(14.dp).height(11.dp),
                    color = IslandGreen,
                    barCount = 3,
                    barWidth = 2.dp,
                    gap = 2.dp
                )
            }
            IslandActivity.NAV -> NavGlyph(color = accent, modifier = Modifier.size(14.dp))
            IslandActivity.TIMER -> Row(verticalAlignment = Alignment.CenterVertically) {
                TimerSatellite(
                    progress = timerProgress(state, now),
                    accent = IslandPurple,
                    diameter = 13.dp
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = formatDuration(state.timerRemainingSeconds(now)),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false
                )
            }
            IslandActivity.RECORDING -> RecordingDot(
                frameTime = frameTime,
                color = IslandPink,
                size = 8.dp
            )
            IslandActivity.CHARGE -> ChargeChip(percent = state.batteryPercent)
            IslandActivity.NOTICE -> if (notice != null) {
                AppBadge(notice = notice, accent = accent, size = 17.dp, corner = 5.dp)
            } else {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f))
                )
            }
            null -> when {
                notice != null -> AppBadge(
                    notice = notice,
                    accent = accent,
                    size = 17.dp,
                    corner = 5.dp
                )
                state.track.hasTrack && settings.showAlbumArt ->
                    ArtworkTile(art = state.track.art, size = 18.dp, corner = 5.dp)
                state.track.hasTrack -> LiveBars(
                    playing = state.track.playing,
                    frameTime = frameTime,
                    modifier = Modifier.width(14.dp).height(11.dp),
                    color = IslandGreen,
                    barCount = 3,
                    barWidth = 2.dp,
                    gap = 2.dp
                )
                state.charging && state.batteryPercent >= 0 -> ChargeChip(
                    percent = state.batteryPercent
                )
                state.hasTimer -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(IslandPurple)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = formatDuration(state.timerRemainingSeconds(now)),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                state.isRecording -> RecordingDot(
                    frameTime = frameTime,
                    color = IslandPink,
                    size = 8.dp
                )
                else -> Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.28f))
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Compact — music / timer / recording live activity
// ---------------------------------------------------------------------------------------------

@Composable
private fun CompactContent(
    state: IslandUiState,
    settings: IslandSettings,
    frameTime: State<Long>,
    now: Long,
    focus: IslandActivity? = null,
    onStopTimer: () -> Unit,
    onStopRecording: () -> Unit
) {
    val activity = focus ?: when {
        state.isRecording -> IslandActivity.RECORDING
        state.track.hasTrack -> IslandActivity.MEDIA
        state.notice != null -> IslandActivity.NOTICE
        state.hasTimer -> IslandActivity.TIMER
        state.charging -> IslandActivity.CHARGE
        else -> null
    }
    val title = when (activity) {
        IslandActivity.RECORDING -> "録音中"
        IslandActivity.MEDIA -> state.track.title.ifBlank { "Pickle Island" }
        IslandActivity.TIMER -> state.timerLabel.ifBlank {
            state.timerAppName.ifBlank { "タイマー" }
        }
        IslandActivity.NAV -> state.navigation?.instruction ?: "ナビ"
        IslandActivity.CHARGE -> if (state.charging) "充電中" else "バッテリー"
        IslandActivity.NOTICE -> state.notice?.title ?: "通知"
        null -> "Pickle Island"
    }

    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
            when (activity) {
                IslandActivity.RECORDING -> Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable { onStopRecording() },
                    contentAlignment = Alignment.Center
                ) {
                    RecordingDot(frameTime = frameTime, color = IslandPink, size = 7.dp)
                }
                IslandActivity.MEDIA -> if (settings.showAlbumArt && state.track.hasTrack) {
                    ArtworkTile(art = state.track.art, size = 20.dp, corner = 6.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        LiveBars(
                            playing = state.track.playing,
                            frameTime = frameTime,
                            modifier = Modifier.width(10.dp).height(8.dp),
                            color = Color.White,
                            barCount = 3,
                            barWidth = 1.5.dp,
                            gap = 1.dp
                        )
                    }
                }
                IslandActivity.TIMER -> Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    TimerSatellite(
                        progress = timerProgress(state, now),
                        accent = IslandPurple,
                        diameter = 13.dp
                    )
                }
                IslandActivity.NAV -> Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    NavGlyph(color = Color.White, modifier = Modifier.size(12.dp))
                }
                IslandActivity.CHARGE -> Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(ChargeGreen.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    BoltGlyph(color = ChargeGreen, modifier = Modifier.size(12.dp))
                }
                IslandActivity.NOTICE -> {
                    val notice = state.notice
                    if (notice != null) {
                        AppBadge(notice = notice, accent = IslandCyan, size = 18.dp, corner = 6.dp)
                    } else {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                        )
                    }
                }
                null -> Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                )
            }
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
        )
        // A minimum, never a maximum: the slot grows to whatever its chip needs so the chip is
        // never squeezed into a second line. The title gives up the space instead.
        Box(modifier = Modifier.widthIn(min = 26.dp), contentAlignment = Alignment.CenterEnd) {
            when (activity) {
                IslandActivity.TIMER -> Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable { onStopTimer() }
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    TimerText(state = state, now = now, accent = Color.White, fontSize = 9.sp)
                }
                IslandActivity.NAV -> Text(
                    text = state.navigation?.distance?.ifBlank { state.navigation?.eta.orEmpty() }
                        .orEmpty(),
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                IslandActivity.CHARGE -> ChargeChip(percent = state.batteryPercent)
                IslandActivity.RECORDING -> LiveBars(
                    playing = true,
                    frameTime = frameTime,
                    modifier = Modifier.width(18.dp).height(12.dp),
                    color = Color.White
                )
                IslandActivity.MEDIA -> if (state.track.playing) {
                    LiveBars(
                        playing = true,
                        frameTime = frameTime,
                        modifier = Modifier.width(18.dp).height(12.dp),
                        color = Color.White
                    )
                } else if (settings.showBattery) {
                    BatteryChip(percent = state.batteryPercent, charging = state.charging)
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                IslandActivity.NOTICE -> Text(
                    text = state.notice?.appName.orEmpty(),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                null -> if (settings.showBattery) {
                    BatteryChip(percent = state.batteryPercent, charging = state.charging)
                } else {
                    Spacer(Modifier.width(1.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The drop-down card
// ---------------------------------------------------------------------------------------------

@Composable
private fun IslandCard(
    state: IslandUiState,
    settings: IslandSettings,
    accent: Color,
    frameTime: State<Long>,
    now: Long,
    wide: Boolean,
    widthDp: Float,
    cornerDp: Float,
    animatedHeightDp: Float,
    contentHeightDp: Float,
    contentAlpha: Float,
    contentScale: Float,
    onCollapse: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onStopTimer: () -> Unit,
    onStopRecording: () -> Unit,
    onOpenNotice: () -> Unit,
    onDismissNotice: () -> Unit,
    onOpenNav: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val shape = RoundedCornerShape(cornerDp.dp)
    val backgroundInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .width(widthDp.dp)
            .height(animatedHeightDp.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        CardSurface(
            state = state,
            settings = settings,
            accent = accent,
            cornerDp = cornerDp
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .graphicsLayer {
                    alpha = contentAlpha
                    scaleX = contentScale
                    scaleY = contentScale
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
        ) {
            // Empty card space closes it; real controls are later siblings and win the hit test.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = backgroundInteraction,
                        indication = null,
                        onClick = onCollapse
                    )
            )

            Box(modifier = Modifier.fillMaxWidth().height(contentHeightDp.dp)) {
                CardContent(
                    state = state,
                    accent = accent,
                    frameTime = frameTime,
                    now = now,
                    wide = wide,
                    onTogglePlay = onTogglePlay,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onStopTimer = onStopTimer,
                    onStopRecording = onStopRecording,
                    onOpenNotice = onOpenNotice,
                    onDismissNotice = onDismissNotice,
                    onOpenNav = onOpenNav,
                    onSeek = onSeek
                )
            }

            // The Xiaomi grab handle at the bottom centre of the card.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 5.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.20f))
            )
        }
    }
}

@Composable
private fun CardContent(
    state: IslandUiState,
    accent: Color,
    frameTime: State<Long>,
    now: Long,
    wide: Boolean,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onStopTimer: () -> Unit,
    onStopRecording: () -> Unit,
    onOpenNotice: () -> Unit,
    onDismissNotice: () -> Unit,
    onOpenNav: () -> Unit,
    onSeek: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        IslandGeometry.sections(state).forEach { section ->
            val sectionModifier = Modifier
                .fillMaxWidth()
                .height(IslandGeometry.heightOf(section, wide).dp)
            when (section) {
                CardSection.MEDIA -> MediaSection(
                    state = state,
                    accent = accent,
                    wide = wide,
                    modifier = sectionModifier,
                    onTogglePlay = onTogglePlay,
                    onNext = onNext,
                    onPrevious = onPrevious,
                    onSeek = onSeek
                )
                CardSection.NAV -> {
                    val nav = state.navigation
                    if (nav != null) {
                        NavSection(
                            nav = nav,
                            accent = accent,
                            wide = wide,
                            modifier = sectionModifier,
                            onOpenNav = onOpenNav
                        )
                    }
                }
                CardSection.NAV_EXTRA -> {
                    val nav = state.navigation
                    if (nav != null) {
                        NavSection(
                            nav = nav,
                            accent = accent,
                            wide = wide,
                            compact = true,
                            modifier = sectionModifier,
                            onOpenNav = onOpenNav
                        )
                    }
                }
                CardSection.NOTICE -> {
                    val notice = state.notice
                    if (notice != null) {
                        NoticeSection(
                            notice = notice,
                            accent = accent,
                            wide = wide,
                            modifier = sectionModifier,
                            onOpenNotice = onOpenNotice,
                            onDismissNotice = onDismissNotice
                        )
                    }
                }
                CardSection.TIMER -> TimerSection(
                    state = state,
                    now = now,
                    accent = accent,
                    wide = wide,
                    modifier = sectionModifier,
                    onStopTimer = onStopTimer
                )
                CardSection.TIMER_EXTRA -> TimerSection(
                    state = state,
                    now = now,
                    accent = accent,
                    wide = wide,
                    compact = true,
                    modifier = sectionModifier,
                    onStopTimer = onStopTimer
                )
                CardSection.RECORDING -> RecordingSection(
                    state = state,
                    now = now,
                    frameTime = frameTime,
                    wide = wide,
                    modifier = sectionModifier,
                    onStopRecording = onStopRecording
                )
                CardSection.RECORDING_EXTRA -> RecordingSection(
                    state = state,
                    now = now,
                    frameTime = frameTime,
                    wide = wide,
                    compact = true,
                    modifier = sectionModifier,
                    onStopRecording = onStopRecording
                )
                CardSection.IDLE -> IdleSection(
                    state = state,
                    frameTime = frameTime,
                    wide = wide,
                    modifier = sectionModifier
                )
                CardSection.CHARGE -> ChargeSection(
                    state = state,
                    frameTime = frameTime,
                    wide = wide,
                    modifier = sectionModifier
                )
                CardSection.ALERT -> AlertSection(
                    state = state,
                    accent = accent,
                    frameTime = frameTime,
                    wide = wide,
                    modifier = sectionModifier,
                    onOpenNotice = onOpenNotice,
                    onDismissNotice = onDismissNotice
                )
            }
        }
    }
}

/** The navigation band: the next turn, the distance left and when you arrive. */
@Composable
private fun NavSection(
    nav: NavInfo,
    accent: Color,
    wide: Boolean,
    modifier: Modifier,
    compact: Boolean = false,
    onOpenNav: () -> Unit
) {
    val iconSize = if (compact) 30.dp else if (wide) 40.dp else 46.dp
    Row(
        modifier = modifier.padding(
            horizontal = 20.dp,
            vertical = if (compact) 8.dp else if (wide) 12.dp else 14.dp
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(RoundedCornerShape(if (compact) 9.dp else 14.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            NavGlyph(color = accent, modifier = Modifier.size(iconSize * 0.6f))
        }
        Spacer(Modifier.width(if (compact) 10.dp else 13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = nav.instruction,
                color = Color.White,
                fontSize = if (compact) 13.sp else 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!compact || nav.eta.isNotBlank()) {
                Text(
                    text = listOf(nav.detail, nav.eta.takeIf { it.isNotBlank() }?.let { "到着 $it" })
                        .filterNotNull()
                        .filter { it.isNotBlank() }
                        .joinToString(" ・ "),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = if (compact) 10.sp else 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (nav.distance.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = nav.distance,
                color = accent,
                fontSize = if (compact) 12.sp else 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        if (!compact) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "開く",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .clickable { onOpenNav() }
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun MediaSection(
    state: IslandUiState,
    accent: Color,
    wide: Boolean,
    modifier: Modifier,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit
) {
    if (wide) {
        Column(modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkTile(art = state.track.art, size = 54.dp, corner = 13.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.track.title,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.track.artist,
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                TransportButton(size = 36.dp, glyphSize = 18.dp, onClick = onPrevious) {
                    drawPreviousGlyph(Color.White)
                }
                Spacer(Modifier.width(6.dp))
                TransportButton(size = 42.dp, glyphSize = 20.dp, onClick = onTogglePlay) {
                    if (state.track.playing) drawPauseGlyph(Color.White) else drawPlayGlyph(Color.White)
                }
                Spacer(Modifier.width(6.dp))
                TransportButton(size = 36.dp, glyphSize = 18.dp, onClick = onNext) {
                    drawNextGlyph(Color.White)
                }
            }
            Spacer(Modifier.height(4.dp))
            MediaProgress(track = state.track, accent = accent, onSeek = onSeek, compact = true)
        }
    } else {
        Column(modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkTile(art = state.track.art, size = 38.dp, corner = 10.dp)
                Spacer(Modifier.width(11.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.track.title,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.track.artist,
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportButton(size = 38.dp, glyphSize = 18.dp, onClick = onPrevious) {
                    drawPreviousGlyph(Color.White)
                }
                Spacer(Modifier.width(22.dp))
                TransportButton(size = 42.dp, glyphSize = 20.dp, onClick = onTogglePlay) {
                    if (state.track.playing) drawPauseGlyph(Color.White) else drawPlayGlyph(Color.White)
                }
                Spacer(Modifier.width(22.dp))
                TransportButton(size = 38.dp, glyphSize = 18.dp, onClick = onNext) {
                    drawNextGlyph(Color.White)
                }
            }
            Spacer(Modifier.height(2.dp))
            MediaProgress(track = state.track, accent = accent, onSeek = onSeek, compact = true)
        }
    }
}

/** The notification card: tap to open the app, swipe up to throw it away. */
@Composable
private fun NoticeSection(
    notice: IslandNotice,
    accent: Color,
    wide: Boolean,
    modifier: Modifier,
    onOpenNotice: () -> Unit,
    onDismissNotice: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragOffset = remember(notice.key) { Animatable(0f) }
    val threshold = with(density) { 52.dp.toPx() }

    Column(
        modifier = modifier
            .graphicsLayer {
                translationY = dragOffset.value
                val fadeRange = 220.dp.toPx()
                alpha = 1f - (abs(dragOffset.value) / fadeRange).coerceIn(0f, 0.7f)
            }
            .pointerInput(notice.key) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffset.value < -threshold) {
                            onDismissNotice()
                        } else {
                            scope.launch {
                                dragOffset.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.6f, stiffness = 520f)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragOffset.animateTo(0f, spring()) }
                    },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        scope.launch {
                            dragOffset.snapTo((dragOffset.value + amount).coerceAtLeast(-780f))
                        }
                    }
                )
            }
            .padding(
                horizontal = 18.dp,
                vertical = if (wide) 10.dp else 12.dp
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onOpenNotice() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppBadge(notice = notice, accent = accent, size = 32.dp, corner = 9.dp)
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = notice.title.ifBlank { notice.appName },
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = notice.text.ifBlank { notice.appName },
                    color = Color.White.copy(alpha = 0.52f),
                    fontSize = 10.sp,
                    maxLines = if (wide) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "開く",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }
        if (!wide) {
            Spacer(Modifier.weight(1f))
            Text(
                text = "上にスワイプで消す",
                color = Color.White.copy(alpha = 0.28f),
                fontSize = 9.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TimerSection(
    state: IslandUiState,
    now: Long,
    accent: Color,
    wide: Boolean,
    modifier: Modifier,
    compact: Boolean = false,
    onStopTimer: () -> Unit
) {
    val remaining = state.timerRemainingSeconds(now)
    val total = state.timerTotalSeconds.coerceAtLeast(1)
    val progress = (remaining.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val ring = if (compact) 22.dp else 30.dp

    Row(
        modifier = modifier.padding(
            horizontal = 20.dp,
            vertical = if (compact) 8.dp else 14.dp
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.size(ring)) {
            drawArc(
                color = Color.White.copy(alpha = 0.14f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = if (compact) 2.5.dp.toPx() else 3.dp.toPx())
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                style = Stroke(
                    width = if (compact) 2.5.dp.toPx() else 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            )
        }
        Spacer(Modifier.width(if (compact) 10.dp else 13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = formatDuration(remaining),
                color = Color.White,
                fontSize = when {
                    compact -> 13.sp
                    wide -> 18.sp
                    else -> 20.sp
                },
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            if (!compact) {
                Text(
                    text = if (state.timerLabel.isBlank()) "タイマー" else state.timerLabel,
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 9.sp
                )
            }
        }
        StopButton(color = Color.White.copy(alpha = 0.72f), filled = false, onClick = onStopTimer)
    }
}

@Composable
private fun RecordingSection(
    state: IslandUiState,
    now: Long,
    frameTime: State<Long>,
    wide: Boolean,
    modifier: Modifier,
    compact: Boolean = false,
    onStopRecording: () -> Unit
) {
    Row(
        modifier = modifier.padding(
            horizontal = 20.dp,
            vertical = if (compact) 8.dp else if (wide) 12.dp else 14.dp
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RecordingDot(frameTime = frameTime, color = IslandPink, size = if (compact) 7.dp else 9.dp)
        Spacer(Modifier.width(9.dp))
        Text(
            text = formatDuration(state.recordingSeconds(now)),
            color = Color.White,
            fontSize = if (compact) 12.sp else 16.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
        Spacer(Modifier.width(10.dp))
        RecordingWave(
            frameTime = frameTime,
            modifier = Modifier.weight(1f).height(if (compact) 16.dp else 20.dp),
            color = IslandPink
        )
        Spacer(Modifier.width(10.dp))
        StopButton(color = IslandPink, filled = true, onClick = onStopRecording)
    }
}

@Composable
private fun IdleSection(
    state: IslandUiState,
    frameTime: State<Long>,
    wide: Boolean,
    modifier: Modifier
) {
    if (wide) {
        Row(
            modifier = modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            JiggingFace(
                size = 44.dp,
                frameTime = frameTime,
                mood = if (state.charging) JiggingMood.HAPPY else JiggingMood.IDLE
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ジギング",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = if (state.charging) {
                        "つないでくれてありがとう。いま充電中だよ"
                    } else {
                        "音楽・通知・充電・タイマーでここに現れます"
                    },
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 10.sp
                )
            }
            if (state.batteryPercent >= 0) {
                BatteryChip(percent = state.batteryPercent, charging = state.charging)
            }
        }
    } else {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            JiggingFace(
                size = 40.dp,
                frameTime = frameTime,
                mood = if (state.charging) JiggingMood.HAPPY else JiggingMood.IDLE
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "ジギング",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (state.charging) {
                    "つないでくれてありがとう。いま充電中だよ"
                } else {
                    "音楽・通知・充電・タイマーでここに現れます"
                },
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 9.sp,
                textAlign = TextAlign.Center
            )
            if (state.batteryPercent >= 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "バッテリー ${state.batteryPercent}%",
                    color = if (state.charging) ChargeGreen else Color.White.copy(alpha = 0.5f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

/** Anker Nano Charger 45W style display: ジギング, big percentage, watts, segmented battery. */
@Composable
private fun ChargeSection(
    state: IslandUiState,
    frameTime: State<Long>,
    wide: Boolean,
    modifier: Modifier
) {
    val percent = state.batteryPercent.coerceAtLeast(0)
    Row(
        modifier = modifier.padding(
            horizontal = 20.dp,
            vertical = if (wide) 12.dp else 14.dp
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        JiggingFace(size = if (wide) 48.dp else 58.dp, frameTime = frameTime, mood = JiggingMood.HAPPY)
        Spacer(Modifier.width(if (wide) 14.dp else 18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$percent%",
                    color = Color.White,
                    fontSize = if (wide) 28.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = (-1).sp
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ChargeGreen.copy(alpha = 0.16f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BoltGlyph(color = ChargeGreen, modifier = Modifier.size(9.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = "45W",
                        color = ChargeGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "PICKLE CHARGE ・ 急速充電中",
                color = ChargeGreen.copy(alpha = 0.78f),
                fontSize = 9.sp,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.height(if (wide) 8.dp else 10.dp))
            SegmentedBattery(percent = percent, frameTime = frameTime, height = if (wide) 10.dp else 12.dp)
        }
    }
}

/** The generic alert band (call, timer finished, recording start, notification). */
@Composable
private fun AlertSection(
    state: IslandUiState,
    accent: Color,
    frameTime: State<Long>,
    wide: Boolean,
    modifier: Modifier,
    onOpenNotice: () -> Unit,
    onDismissNotice: () -> Unit
) {
    val notice = state.notice
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragOffset = remember(notice?.key) { Animatable(0f) }
    val threshold = with(density) { 46.dp.toPx() }

    Row(
        modifier = modifier
            .graphicsLayer {
                translationY = dragOffset.value
                val fadeRange = 220.dp.toPx()
                alpha = 1f - (abs(dragOffset.value) / fadeRange).coerceIn(0f, 0.7f)
            }
            .pointerInput(notice?.key) {
                if (state.alertKind != AlertKind.NOTIFICATION) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffset.value < -threshold) {
                            onDismissNotice()
                        } else {
                            scope.launch { dragOffset.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 560f)) }
                        }
                    },
                    onDragCancel = { scope.launch { dragOffset.animateTo(0f, spring()) } },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        scope.launch { dragOffset.snapTo((dragOffset.value + amount).coerceAtLeast(-680f)) }
                    }
                )
            }
            .then(
                if (state.alertKind == AlertKind.NOTIFICATION) {
                    Modifier.clickable { onOpenNotice() }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 18.dp, vertical = if (wide) 12.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            state.alertKind == AlertKind.NOTIFICATION && notice != null ->
                AppBadge(notice = notice, accent = accent, size = if (wide) 34.dp else 38.dp, corner = 10.dp)
            state.alertKind == AlertKind.RECORDING -> Box(
                modifier = Modifier
                    .size(if (wide) 34.dp else 38.dp)
                    .clip(CircleShape)
                    .background(IslandPink.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                RecordingDot(frameTime = frameTime, color = IslandPink, size = 14.dp)
            }
            else -> JiggingFace(
                size = if (wide) 36.dp else 40.dp,
                frameTime = frameTime,
                mood = JiggingMood.HAPPY
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.alertTitle,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (state.alertText.isNotBlank()) {
                Text(
                    text = state.alertText,
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 10.sp,
                    maxLines = if (wide) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            state.alertKind == AlertKind.NOTIFICATION -> Text(
                text = notice?.appName ?: "",
                color = Color.White.copy(alpha = 0.4f),
                fontSize = 9.sp,
                maxLines = 1
            )
            else -> BatteryChip(percent = state.batteryPercent, charging = state.charging)
        }
    }
}

@Composable
private fun StopButton(color: Color, filled: Boolean, onClick: () -> Unit) {
    Text(
        text = "停止",
        color = if (filled) color else color,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (filled) color.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

// ---------------------------------------------------------------------------------------------
// ジギング — the Pickle AI character
// ---------------------------------------------------------------------------------------------

enum class JiggingMood { IDLE, HAPPY }

/**
 * ジギング: a water-blue rounded square with two tall black eyes.
 * Idle it blinks and looks around; charging it smiles with sparkles.
 */
@Composable
fun JiggingFace(
    size: Dp,
    frameTime: State<Long>,
    modifier: Modifier = Modifier,
    mood: JiggingMood = JiggingMood.IDLE
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val seconds = (frameTime.value % 60000L) / 1000f
        val bob = if (mood == JiggingMood.HAPPY) {
            abs(sin(seconds * 5.2f)) * s * 0.055f
        } else {
            sin(seconds * 1.7f) * s * 0.02f
        }
        val bodyW = s * 0.88f
        val bodyH = s * 0.88f
        val left = (s - bodyW) / 2f
        val top = (s - bodyH) / 2f - bob

        // Halo glow so the little guy lights up the black capsule.
        drawRoundRect(
            color = JiggingBlue.copy(alpha = 0.20f),
            topLeft = Offset(left - s * 0.035f, top - s * 0.035f),
            size = Size(bodyW + s * 0.07f, bodyH + s * 0.07f),
            cornerRadius = CornerRadius(bodyW * 0.36f)
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFA9F0FF), Color(0xFF38BDF8), Color(0xFF0EA5E9)),
                startY = top,
                endY = top + bodyH
            ),
            topLeft = Offset(left, top),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(bodyW * 0.33f)
        )

        // Gloss on the top of the head.
        drawRoundRect(
            color = Color.White.copy(alpha = 0.30f),
            topLeft = Offset(left + bodyW * 0.16f, top + bodyH * 0.09f),
            size = Size(bodyW * 0.68f, bodyH * 0.13f),
            cornerRadius = CornerRadius(bodyH * 0.065f)
        )

        val ink = Color(0xFF07131B)
        val eyeW = bodyW * 0.125f
        val eyeH = bodyH * 0.42f
        val eyeGap = bodyW * 0.155f
        val eyeCenterY = top + bodyH * 0.54f
        val lookX = sin(seconds * 0.55f) * bodyW * 0.045f
        val blinkCycle = (seconds + 0.7f) % 4.4f
        val blink = if (blinkCycle < 0.18f) {
            val t = blinkCycle / 0.18f
            1f - sin(t * Math.PI.toFloat()) * 0.92f
        } else {
            1f
        }

        if (mood == JiggingMood.HAPPY) {
            val eyeStroke = Stroke(width = s * 0.075f, cap = StrokeCap.Round)
            val arcW = eyeW * 2.1f
            val arcH = eyeH * 0.62f
            val arcY = eyeCenterY - arcH * 0.55f
            drawArc(
                color = ink,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(left + bodyW / 2f - eyeGap - arcW / 2f, arcY),
                size = Size(arcW, arcH),
                style = eyeStroke
            )
            drawArc(
                color = ink,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(left + bodyW / 2f + eyeGap - arcW / 2f, arcY),
                size = Size(arcW, arcH),
                style = eyeStroke
            )
            // Happy little smile.
            drawArc(
                color = ink.copy(alpha = 0.9f),
                startAngle = 20f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(
                    left + bodyW / 2f - bodyW * 0.16f,
                    eyeCenterY + bodyH * 0.10f
                ),
                size = Size(bodyW * 0.32f, bodyH * 0.18f),
                style = Stroke(width = s * 0.045f, cap = StrokeCap.Round)
            )

            // Sparkles: Anker-Nano style twinkles that breathe.
            val sparkle = 0.55f + 0.45f * sin(seconds * 4.2f)
            sparkle(
                center = Offset(left + bodyW * 0.98f, top + bodyH * 0.16f),
                radius = s * 0.11f * sparkle,
                color = Color.White.copy(alpha = 0.9f)
            )
            sparkle(
                center = Offset(left + bodyW * 0.02f, top + bodyH * 0.78f),
                radius = s * 0.075f * (0.5f + 0.5f * sin(seconds * 3.1f + 1.4f)),
                color = ChargeGreen.copy(alpha = 0.85f)
            )
        } else {
            val eyeTop = eyeCenterY - eyeH * blink / 2f
            drawRoundRect(
                color = ink,
                topLeft = Offset(
                    left + bodyW / 2f - eyeGap - eyeW / 2f + lookX,
                    eyeTop
                ),
                size = Size(eyeW, eyeH * blink),
                cornerRadius = CornerRadius(eyeW / 2f, eyeW / 2f)
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(
                    left + bodyW / 2f + eyeGap - eyeW / 2f + lookX,
                    eyeTop
                ),
                size = Size(eyeW, eyeH * blink),
                cornerRadius = CornerRadius(eyeW / 2f, eyeW / 2f)
            )
        }
    }
}

private fun DrawScope.sparkle(center: Offset, radius: Float, color: Color) {
    if (radius <= 0.01f) return
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticBezierTo(center.x + radius * 0.18f, center.y - radius * 0.18f, center.x + radius, center.y)
        quadraticBezierTo(center.x + radius * 0.18f, center.y + radius * 0.18f, center.x, center.y + radius)
        quadraticBezierTo(center.x - radius * 0.18f, center.y + radius * 0.18f, center.x - radius, center.y)
        quadraticBezierTo(center.x - radius * 0.18f, center.y - radius * 0.18f, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = color)
}

@Composable
private fun BoltGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.58f, 0f)
            lineTo(size.width * 0.08f, size.height * 0.56f)
            lineTo(size.width * 0.46f, size.height * 0.56f)
            lineTo(size.width * 0.38f, size.height)
            lineTo(size.width * 0.94f, size.height * 0.40f)
            lineTo(size.width * 0.54f, size.height * 0.40f)
            close()
        }
        drawPath(path = path, color = color)
    }
}

/**
 * "⚡55%" — always one line. The bolt, the spacing and the type are kept small enough that even
 * "100%" fits inside the compact pill beside the title, and `softWrap = false` makes a second
 * line impossible instead of letting the percentage fold under the bolt and get clipped.
 */
@Composable
private fun ChargeChip(percent: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        BoltGlyph(color = ChargeGreen, modifier = Modifier.size(9.dp))
        Text(
            text = "$percent%",
            color = ChargeGreen,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}

@Composable
private fun SegmentedBattery(
    percent: Int,
    frameTime: State<Long>,
    segments: Int = 18,
    height: Dp = 12.dp
) {
    Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
        val gap = size.width * 0.012f
        val segW = (size.width - gap * (segments - 1)) / segments
        val filled = ((percent.coerceIn(0, 100) / 100f) * segments).toInt()
        val seconds = (frameTime.value % 60000L) / 1000f
        val pulse = 0.55f + 0.45f * sin(seconds * 3.2f)
        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val on = i < filled
            drawRoundRect(
                color = when {
                    on && i == filled - 1 -> ChargeGreen.copy(alpha = 0.45f + 0.55f * pulse)
                    on -> ChargeGreen.copy(alpha = 0.92f)
                    else -> Color.White.copy(alpha = 0.09f)
                },
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
                cornerRadius = CornerRadius(segW * 0.4f)
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------

@Composable
private fun MediaProgress(
    track: TrackInfo,
    accent: Color,
    onSeek: (Long) -> Unit,
    compact: Boolean = false
) {
    val duration = track.durationMs.coerceAtLeast(1L)
    val position = track.positionMs.coerceIn(0L, duration)
    val fraction = (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val dragFraction = remember { mutableStateOf<Float?>(null) }
    val shown = dragFraction.value ?: fraction
    val shownPosition = (shown * duration).toLong()
    val fontSize = if (compact) 11.sp else 12.sp
    val labels = true

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (labels) {
            Text(
                text = formatTime(shownPosition),
                color = Color.White,
                fontSize = fontSize,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.width(48.dp)
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(if (compact) 20.dp else 26.dp)
                .pointerInput(duration) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeek((ratio * duration).toLong())
                    }
                }
                .pointerInput(duration) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            dragFraction.value = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            dragFraction.value = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val target = dragFraction.value
                            dragFraction.value = null
                            if (target != null) onSeek((target * duration).toLong())
                        },
                        onDragCancel = { dragFraction.value = null }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(if (compact) 4.dp else 5.dp)) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    size = size,
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                )
                drawRoundRect(
                    color = accent,
                    size = Size(size.width * shown, size.height),
                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                )
            }
        }
        if (labels) {
            Text(
                text = "-" + formatTime(duration - shownPosition),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = fontSize,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.End,
                modifier = Modifier.width(54.dp)
            )
        }
    }
}

private fun formatTime(millis: Long): String {
    val total = (millis / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

@Composable
private fun ArtworkTile(art: Bitmap?, size: Dp, corner: Dp) {
    if (art != null) {
        val image = remember(art) { art.asImageBitmap() }
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Color.White.copy(alpha = 0.08f))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "♪",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** The notification's app icon — or its initial, so you can still tell who it came from. */
@Composable
private fun AppBadge(notice: IslandNotice, accent: Color, size: Dp, corner: Dp) {
    val icon = notice.icon
    if (icon != null) {
        val image = remember(icon) { icon.asImageBitmap() }
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(Color.White.copy(alpha = 0.06f))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(accent.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = notice.appName.take(1).ifBlank { "N" },
                color = accent,
                fontSize = (size.value * 0.48f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun BatteryChip(percent: Int, charging: Boolean) {
    if (percent >= 0) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (charging) {
                BoltGlyph(color = ChargeGreen, modifier = Modifier.size(8.dp))
            }
            Text(
                text = "$percent%",
                color = if (charging) ChargeGreen else Color.White.copy(alpha = 0.72f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun TimerText(
    state: IslandUiState,
    now: Long,
    accent: Color,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(IslandPurple)
        )
        Text(
            text = formatDuration(state.timerRemainingSeconds(now)),
            color = accent,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun formatDuration(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

@Composable
private fun RecordingDot(frameTime: State<Long>, color: Color, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val seconds = (frameTime.value % 60000L) / 1000f
                val pulse = 0.5f + 0.5f * sin(seconds * 5.4f)
                alpha = 0.55f + 0.45f * pulse
                scaleX = 0.86f + 0.2f * pulse
                scaleY = 0.86f + 0.2f * pulse
            }
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * Equalizer that reads the frame clock inside the draw phase, so it updates every display frame
 * without recomposing anything.
 */
@Composable
private fun LiveBars(
    playing: Boolean,
    frameTime: State<Long>,
    modifier: Modifier = Modifier,
    color: Color = IslandCyan,
    barCount: Int = 5,
    barWidth: Dp = 2.5.dp,
    gap: Dp = 2.5.dp
) {
    Canvas(modifier = modifier) {
        val seconds = (frameTime.value % 60000L) / 1000f
        val barPx = barWidth.toPx()
        val gapPx = gap.toPx()
        val totalWidth = barCount * barPx + (barCount - 1) * gapPx
        val startX = (size.width - totalWidth) / 2f

        for (index in 0 until barCount) {
            val level = if (playing) {
                val speed = 1.05f + index * 0.07f
                val phase = seconds * speed * 2f * Math.PI.toFloat() + index * 1.1f
                val wave = 0.5f + 0.5f * sin(phase)
                val flutter = 0.15f * sin(seconds * (5.3f + index * 0.4f) + index)
                (0.22f + 0.62f * wave + flutter).coerceIn(0.15f, 1f)
            } else {
                0.2f
            }
            val barHeight = size.height * level
            drawRoundRect(
                color = color.copy(alpha = if (playing) 0.95f else 0.4f),
                topLeft = Offset(startX + index * (barPx + gapPx), (size.height - barHeight) / 2f),
                size = Size(barPx, barHeight),
                cornerRadius = CornerRadius(barPx / 2f, barPx / 2f)
            )
        }
    }
}

/** The wider, denser waveform used by the recording live activity. */
@Composable
private fun RecordingWave(
    frameTime: State<Long>,
    modifier: Modifier = Modifier,
    color: Color = IslandPink
) {
    Canvas(modifier = modifier) {
        val seconds = (frameTime.value % 60000L) / 1000f
        val barCount = 26
        val step = size.width / barCount
        for (index in 0 until barCount) {
            val phase = seconds * (2.2f + index * 0.03f) + index * 0.45f
            val envelope = 0.55f + 0.45f * sin(seconds * 0.6f + index * 0.12f)
            val level = ((0.25f + 0.75f * abs(sin(phase))) * envelope).coerceIn(0.08f, 1f)
            val barHeight = size.height * level
            drawRoundRect(
                color = color.copy(alpha = 0.85f),
                topLeft = Offset(index * step, (size.height - barHeight) / 2f),
                size = Size(step * 0.5f, barHeight),
                cornerRadius = CornerRadius(step * 0.25f, step * 0.25f)
            )
        }
    }
}

@Composable
private fun TransportButton(
    onClick: () -> Unit,
    size: Dp = 52.dp,
    glyphSize: Dp = 22.dp,
    draw: DrawScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val highlight by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(durationMillis = if (pressed) 90 else 260),
        label = "transportHighlight"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (highlight > 0.01f) {
                drawCircle(
                    color = Color(0xFF3A3A3C).copy(alpha = 0.92f * highlight),
                    radius = this.size.minDimension / 2f
                )
            }
        }
        Canvas(modifier = Modifier.size(glyphSize)) {
            draw()
        }
    }
}

private fun DrawScope.drawPlayGlyph(color: Color) {
    val path = Path().apply {
        moveTo(size.width * 0.16f, 0f)
        lineTo(size.width, size.height * 0.5f)
        lineTo(size.width * 0.16f, size.height)
        close()
    }
    drawPath(path = path, color = color)
}

private fun DrawScope.drawPauseGlyph(color: Color) {
    val barWidth = size.width * 0.28f
    drawRoundRect(
        color = color,
        topLeft = Offset(0f, 0f),
        size = Size(barWidth, size.height),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width - barWidth, 0f),
        size = Size(barWidth, size.height),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
    )
}

private fun DrawScope.drawNextGlyph(color: Color) {
    val path = Path().apply {
        moveTo(0f, 0f)
        lineTo(size.width * 0.66f, size.height * 0.5f)
        lineTo(0f, size.height)
        close()
    }
    drawPath(path = path, color = color)
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width * 0.78f, 0f),
        size = Size(size.width * 0.22f, size.height),
        cornerRadius = CornerRadius(size.width * 0.11f, size.width * 0.11f)
    )
}

private fun DrawScope.drawPreviousGlyph(color: Color) {
    scale(scaleX = -1f, scaleY = 1f, pivot = center) {
        drawNextGlyph(color)
    }
}
