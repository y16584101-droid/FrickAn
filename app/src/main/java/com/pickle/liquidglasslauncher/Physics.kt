package com.pickle.liquidglasslauncher

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jbox2d.callbacks.ContactImpulse
import org.jbox2d.callbacks.ContactListener
import org.jbox2d.collision.Manifold
import org.jbox2d.collision.shapes.CircleShape as JCircleShape
import org.jbox2d.collision.shapes.PolygonShape
import org.jbox2d.common.Vec2
import org.jbox2d.dynamics.Body
import org.jbox2d.dynamics.BodyDef
import org.jbox2d.dynamics.BodyType
import org.jbox2d.dynamics.FixtureDef
import org.jbox2d.dynamics.World
import org.jbox2d.dynamics.contacts.Contact
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The icon playground, driven by JBox2D — a real rigid-body engine (gravity, mass,
 * restitution, friction, rotation, pairwise collisions), not a tween pretending to be one.
 *
 * Coordinates are pixels divided by [PPM], so one metre ≈ 100 px: JBox2D's internal
 * tolerances are tuned for metre-sized bodies.
 */
class PhysicsWorld(
    private val widthPx: Float,
    private val heightPx: Float,
    private val radiusPx: Float,
    private val items: List<HomeItem>
) {

    companion object {
        const val PPM = 100f
    }

    class Entry(val item: HomeItem, val body: Body) {
        var grabbed = false
    }

    private val world = World(Vec2(0f, 0f))
    val entries: List<Entry>
    private var impact = 0f
    private var lastImpactAt = 0L

    var gravityY: Float = 9.8f
        set(value) {
            field = value
            try {
                world.setGravity(Vec2(0f, value))
            } catch (t: Throwable) {
            }
        }

    init {
        val r = (radiusPx / PPM).coerceIn(0.12f, 1.4f)
        val cols = 4
        val cellW = widthPx / cols
        val cellH = minOf(cellW * 1.24f, heightPx / 6f)

        val made = ArrayList<Entry>(items.size)
        items.forEachIndexed { index, item ->
            val col = index % cols
            val row = index / cols
            val x = ((col + 0.5f) * cellW) / PPM
            // start above the screen so entering physics is a real drop, not a nudge
            val y = -0.45f - row * 0.22f - (index % 3) * 0.06f
            val def = BodyDef().apply {
                type = BodyType.DYNAMIC
                position = Vec2(x, y)
                angle = (index % 5 - 2) * 0.08f
                linearDamping = 0.05f
                angularDamping = 0.18f
                allowSleep = true
                awake = true
                fixedRotation = false
            }
            val body = world.createBody(def)
            val shape = JCircleShape().apply { m_radius = r }
            val fixture = FixtureDef().apply {
                this.shape = shape
                density = 1f
                friction = 0.38f
                restitution = 0.66f
            }
            body.createFixture(fixture)
            made.add(Entry(item, body))
        }
        entries = made

        addWalls()

        world.setContactListener(object : ContactListener {
            override fun beginContact(contact: Contact) {}

            override fun endContact(contact: Contact) {}

            override fun preSolve(contact: Contact, oldManifold: Manifold?) {}

            override fun postSolve(contact: Contact, impulse: ContactImpulse?) {
                if (impulse == null) return
                var biggest = 0f
                for (i in 0 until impulse.count) {
                    biggest = max(biggest, abs(impulse.normalImpulses[i]))
                }
                if (biggest > 1.2f) impact = max(impact, biggest)
            }
        })
    }

    private fun addWalls() {
        val w = widthPx / PPM
        val h = heightPx / PPM
        val t = 0.5f
        wall(w / 2f, h + t, w / 2f + t, t)      // floor
        wall(w / 2f, -8f, w / 2f + t, t)        // ceiling, far above so icons can drop in
        wall(-t, h / 2f, t, h / 2f + t)         // left
        wall(w + t, h / 2f, t, h / 2f + t)      // right
    }

    private fun wall(cx: Float, cy: Float, hx: Float, hy: Float) {
        try {
            val def = BodyDef().apply {
                type = BodyType.STATIC
                position = Vec2(cx, cy)
            }
            val body = world.createBody(def)
            val shape = PolygonShape().apply { setAsBox(hx, hy) }
            val fd = FixtureDef().apply {
                this.shape = shape
                friction = 0.6f
                restitution = 0.32f
                density = 0f
            }
            body.createFixture(fd)
        } catch (t: Throwable) {
        }
    }

    fun step(dt: Float) {
        try {
            world.step(dt.coerceIn(1f / 240f, 1f / 30f), 8, 3)
        } catch (t: Throwable) {
            // a numerical blow-up must never kill the launcher
        }
    }

    fun positionOf(entry: Entry): Offset = try {
        Offset(entry.body.position.x * PPM, entry.body.position.y * PPM)
    } catch (t: Throwable) {
        Offset.Zero
    }

    fun angleDegrees(entry: Entry): Float = try {
        Math.toDegrees(entry.body.angle.toDouble()).toFloat()
    } catch (t: Throwable) {
        0f
    }

    fun grab(entry: Entry, at: Offset) {
        try {
            entry.grabbed = true
            entry.body.type = BodyType.KINEMATIC
            entry.body.setTransform(Vec2(at.x / PPM, at.y / PPM), entry.body.angle)
            entry.body.setLinearVelocity(Vec2(0f, 0f))
            entry.body.setAngularVelocity(0f)
        } catch (t: Throwable) {
        }
    }

    fun move(entry: Entry, at: Offset, spin: Float) {
        try {
            if (!entry.grabbed) return
            entry.body.setTransform(Vec2(at.x / PPM, at.y / PPM), entry.body.angle)
            entry.body.setAngularVelocity(spin)
        } catch (t: Throwable) {
        }
    }

    fun release(entry: Entry, velocityPxPerSec: Offset) {
        try {
            entry.grabbed = false
            entry.body.type = BodyType.DYNAMIC
            val vx = (velocityPxPerSec.x / PPM).coerceIn(-22f, 22f)
            val vy = (velocityPxPerSec.y / PPM).coerceIn(-22f, 22f)
            entry.body.setLinearVelocity(Vec2(vx, vy))
            entry.body.setAngularVelocity((velocityPxPerSec.x / PPM) * 1.6f)
        } catch (t: Throwable) {
        }
    }

    /** A gust of random sideways force — the "横風" that makes the drop lively. */
    fun wind(power: Float = 1f) {
        try {
            val rnd = java.util.Random(System.nanoTime())
            entries.forEach { entry ->
                if (entry.grabbed) return@forEach
                entry.body.type = BodyType.DYNAMIC
                val fx = (rnd.nextFloat() - 0.5f) * 9f * power
                val fy = (0.4f + rnd.nextFloat() * 0.6f) * 4f * power
                entry.body.applyLinearImpulse(
                    Vec2(fx * entry.body.mass, fy * entry.body.mass),
                    entry.body.worldCenter
                )
                entry.body.setAngularVelocity((rnd.nextFloat() - 0.5f) * 9f)
            }
        } catch (t: Throwable) {
        }
    }

    /** A tap ripple: everything within [radiusPx] is blown away from the touch point. */
    fun push(at: Offset, power: Float = 1f, radiusPx: Float = 340f) {
        try {
            val px = at.x / PPM
            val py = at.y / PPM
            val r = radiusPx / PPM
            entries.forEach { entry ->
                if (entry.grabbed) return@forEach
                val dx = entry.body.position.x - px
                val dy = entry.body.position.y - py
                val d = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(0.05f)
                if (d > r) return@forEach
                val fall = (1f - d / r) * power
                entry.body.type = BodyType.DYNAMIC
                entry.body.applyLinearImpulse(
                    Vec2(dx / d * fall * 14f * entry.body.mass, (dy / d * 0.8f - 0.6f) * fall * 12f * entry.body.mass),
                    entry.body.worldCenter
                )
                entry.body.setAngularVelocity((dx / d) * fall * 6f)
            }
            impact = max(impact, 2f)
        } catch (t: Throwable) {
        }
    }

    /** Shake the device (or press "ゆらす"): every icon gets a random kick. */
    fun shake(power: Float = 1f) {
        try {
            val rnd = java.util.Random(System.nanoTime())
            entries.forEach { entry ->
                if (entry.grabbed) return@forEach
                entry.body.type = BodyType.DYNAMIC
                val fx = (rnd.nextFloat() - 0.5f) * 26f * power
                val fy = (-0.35f - rnd.nextFloat()) * 14f * power
                entry.body.applyLinearImpulse(
                    Vec2(fx * entry.body.mass, fy * entry.body.mass),
                    entry.body.worldCenter
                )
                entry.body.setAngularVelocity((rnd.nextFloat() - 0.5f) * 12f)
            }
        } catch (t: Throwable) {
        }
    }

    /** Drops every icon again from above the screen. */
    fun reset() {
        try {
            val cols = 4
            val cellW = widthPx / cols
            entries.forEachIndexed { index, entry ->
                val col = index % cols
                val row = index / cols
                entry.grabbed = false
                entry.body.type = BodyType.DYNAMIC
                entry.body.setTransform(
                    Vec2(((col + 0.5f) * cellW) / PPM, -0.45f - row * 0.22f),
                    0f
                )
                entry.body.setLinearVelocity(Vec2(0f, 1.5f))
                entry.body.setAngularVelocity(0f)
            }
        } catch (t: Throwable) {
        }
    }

    /** Strongest collision since the last call, for haptics. */
    fun takeImpact(): Float {
        val now = System.currentTimeMillis()
        if (now - lastImpactAt < 90L) return 0f
        val v = impact
        if (v > 0f) {
            impact = 0f
            lastImpactAt = now
        }
        return v
    }
}

/**
 * The physics home screen: the page's icons become rigid bodies that fall, bounce,
 * collide and spin. Drag to fling, tap to launch, shake or press ゆらす to scatter.
 */
@Composable
fun PhysicsPlaygroundOverlay(
    model: LauncherModel,
    items: List<HomeItem>,
    visible: Boolean,
    onClose: () -> Unit
) {
    if (!visible) return
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val iconDp = 58.dp
    val iconPx = with(density) { iconDp.toPx() }
    var tick by remember { mutableLongStateOf(0L) }
    var gravIndex by remember { mutableIntStateOf(1) }
    val gravities = listOf("月面" to 1.6f, "地球" to 9.8f, "木星" to 24.8f)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // swallow taps and drags on the empty area so the home pager below stays still
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(Unit) {
                detectDragGestures { change, _ -> change.consume() }
            }
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val radius = (iconPx / 2f).coerceAtMost(minOf(wPx, hPx) * 0.12f)

        val world = remember(wPx, hPx, items.map { it.id }) {
            try {
                PhysicsWorld(wPx, hPx, radius, items)
            } catch (t: Throwable) {
                null
            }
        }

        LaunchedEffect(world, gravIndex) {
            val w = world ?: return@LaunchedEffect
            w.gravityY = gravities[gravIndex].second
            // entering physics = a real drop from above, with a sideways gust
            w.reset()
            w.wind(1f)
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last == 0L) last = now
                    val dt = ((now - last) / 1_000_000_000.0).toFloat()
                    last = now
                    w.step(dt)
                    tick = tick + 1
                }
                if (w.takeImpact() > 5.5f) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }

        var rippleCenter by remember { mutableStateOf<Offset?>(null) }
        val rippleP = remember { Animatable(0f) }
        val fxScope = rememberCoroutineScope()

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.22f))
                .pointerInput(world) {
                    detectTapGestures { pos ->
                        rippleCenter = pos
                        fxScope.launch {
                            rippleP.snapTo(0f)
                            rippleP.animateTo(1f, tween(620))
                        }
                        world?.push(pos, 1f)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
        )

        // tap ripple: two expanding rings, drawn under the icons
        Canvas(Modifier.fillMaxSize()) {
            val c = rippleCenter
            if (c != null && rippleP.value > 0f) {
                val p = rippleP.value
                drawCircle(
                    color = Color.White.copy(alpha = (1f - p) * 0.38f),
                    radius = p * size.minDimension * 0.62f + 12f,
                    center = c,
                    style = Stroke(width = 2f + 11f * (1f - p))
                )
                drawCircle(
                    color = LG.Cyan.copy(alpha = (1f - p) * 0.26f),
                    radius = p * size.minDimension * 0.46f + 6f,
                    center = c,
                    style = Stroke(width = 1.5f + 7f * (1f - p))
                )
            }
        }

        val w = world
        if (w != null) {
            for (entry in w.entries) {
                val item = entry.item
                var dragPos by remember(entry) { mutableStateOf(Offset.Zero) }
                var lastMoveAt by remember(entry) { mutableStateOf(0L) }
                var velocity by remember(entry) { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .size(iconDp)
                        .offset {
                            // read tick so this layout lambda re-runs every simulation frame
                            val frame = tick
                            if (frame < 0L) return@offset IntOffset.Zero
                            val p = w.positionOf(entry)
                            IntOffset((p.x - radius).roundToInt(), (p.y - radius).roundToInt())
                        }
                        .graphicsLayer {
                            rotationZ = w.angleDegrees(entry)
                        }
                        .pointerInput(item.id) {
                            detectTapGestures(onTap = { model.launch(item.pkg) })
                        }
                        .pointerInput(item.id) {
                            detectDragGestures(
                                onDragStart = {
                                    dragPos = w.positionOf(entry)
                                    velocity = Offset.Zero
                                    lastMoveAt = System.currentTimeMillis()
                                    w.grab(entry, dragPos)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    val now = System.currentTimeMillis()
                                    val dt = if (lastMoveAt == 0L) 16f
                                    else (now - lastMoveAt).toFloat().coerceIn(8f, 60f)
                                    lastMoveAt = now
                                    dragPos = Offset(dragPos.x + amount.x, dragPos.y + amount.y)
                                    velocity = Offset(
                                        velocity.x * 0.6f + (amount.x / dt) * 1000f * 0.4f,
                                        velocity.y * 0.6f + (amount.y / dt) * 1000f * 0.4f
                                    )
                                    w.move(entry, dragPos, amount.x / radius * 4f)
                                },
                                onDragEnd = { w.release(entry, velocity) },
                                onDragCancel = { w.release(entry, Offset.Zero) }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isFolder) {
                        FolderIcon(model = model, folder = item, size = iconDp)
                    } else {
                        AppIcon(model = model, pkg = item.pkg, label = item.label, size = iconDp)
                    }
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp)
        ) {
            GlassSurface(
                shape = RoundedCornerShape(26.dp),
                tint = Color(0xFF08131E).copy(alpha = 0.42f),
                borderAlpha = 0.8f,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlyphView(Glyph.Sparkle, size = 15.dp, color = LG.Cyan)
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Txt("物理モード", size = 13.sp, weight = FontWeight.SemiBold)
                        Txt("振る・弾く・タップで波紋", size = 9.5.sp, color = LG.Sub)
                    }
                    Spacer(Modifier.width(12.dp))
                    for ((i, g) in gravities.withIndex()) {
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(
                                    if (i == gravIndex) LG.Cyan.copy(alpha = 0.85f)
                                    else Color.White.copy(alpha = 0.12f)
                                )
                                .pointerInput(i) {
                                    detectTapGestures {
                                        gravIndex = i
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Txt(
                                g.first,
                                size = 9.5.sp,
                                color = if (i == gravIndex) Color(0xFF04212B) else LG.Text,
                                weight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.width(5.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                    GlassCircle(
                        size = 26.dp,
                        tint = Color.White.copy(alpha = 0.16f),
                        onClick = {
                            w?.reset()
                            w?.wind(1.2f)
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    ) {
                        GlyphView(Glyph.Rotate, size = 12.dp, color = LG.Text, stroke = 1.8.dp)
                    }
                    Spacer(Modifier.width(6.dp))
                    GlassCircle(
                        size = 26.dp,
                        tint = Color.White.copy(alpha = 0.16f),
                        onClick = onClose
                    ) {
                        GlyphView(Glyph.Close, size = 11.dp, color = LG.Text, stroke = 2.dp)
                    }
                }
            }
        }
    }
}

/**
 * Shake-to-enter-physics: a real accelerometer listener with a low-pass gravity estimate
 * so ordinary hand movement does not trigger it. Fully guarded — no sensor, no problem.
 */
@Composable
fun ShakeListener(enabled: Boolean, onShake: () -> Unit) {
    val context = LocalContext.current
    val latest by rememberUpdatedState(onShake)
    DisposableEffect(enabled, context) {
        if (!enabled) return@DisposableEffect onDispose { }
        val manager = try {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        } catch (t: Throwable) {
            null
        }
        val sensor = try {
            manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } catch (t: Throwable) {
            null
        }
        if (manager == null || sensor == null) return@DisposableEffect onDispose { }

        var lastShake = 0L
        val listener = object : SensorEventListener {
            private var gx = 0f
            private var gy = 0f
            private var gz = 0f
            private var primed = false

            override fun onSensorChanged(event: SensorEvent?) {
                val e = event ?: return
                val x = e.values[0]
                val y = e.values[1]
                val z = e.values[2]
                if (!primed) {
                    gx = x; gy = y; gz = z; primed = true
                    return
                }
                // low-pass gravity estimate, then look at the residual
                gx += (x - gx) * 0.12f
                gy += (y - gy) * 0.12f
                gz += (z - gz) * 0.12f
                val dx = x - gx
                val dy = y - gy
                val dz = z - gz
                val force = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
                val now = System.currentTimeMillis()
                if (force > 11.5f && now - lastShake > 1400L) {
                    lastShake = now
                    try {
                        latest()
                    } catch (t: Throwable) {
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        try {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        } catch (t: Throwable) {
            return@DisposableEffect onDispose { }
        }
        onDispose {
            try {
                manager.unregisterListener(listener)
            } catch (t: Throwable) {
            }
        }
    }
}
