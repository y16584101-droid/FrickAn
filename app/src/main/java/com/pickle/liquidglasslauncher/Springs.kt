package com.pickle.liquidglasslauncher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * A single float driven by a real `SpringAnimation` (androidx.dynamicanimation).
 *
 * Unlike a tween, the animation carries velocity: a press that is released mid-flight
 * keeps its momentum, overshoots, and settles — the bounce is solved from mass,
 * stiffness and damping ratio rather than being hand-keyed, so rapid taps pile up
 * naturally ("ぷるぷる").
 */
class SpringFloat(initial: Float = 0f) {

    var value by mutableFloatStateOf(initial)
        private set

    private var animation: SpringAnimation? = null
    private var lastSetAt = 0L
    private var estimatedVelocity = 0f

    private val property = object : FloatPropertyCompat<SpringFloat>("value") {
        override fun getValue(`object`: SpringFloat): Float = `object`.value
        override fun setValue(`object`: SpringFloat, v: Float) {
            // estimate the real velocity from successive frames (used to stretch the knob)
            val now = System.nanoTime()
            if (lastSetAt != 0L) {
                val dt = (now - lastSetAt) / 1_000_000_000f
                if (dt > 0.001f && dt < 0.2f) {
                    estimatedVelocity = estimatedVelocity * 0.6f + ((v - `object`.value) / dt) * 0.4f
                }
            }
            lastSetAt = now
            `object`.value = v
        }
    }

    /** Current velocity in units/second, estimated from the animation's own frames. */
    fun velocity(): Float = estimatedVelocity

    fun animateTo(
        target: Float,
        velocity: Float = 0f,
        dampingRatio: Float = SpringForce.DAMPING_RATIO_LOW_BOUNCY,
        stiffness: Float = 900f
    ) {
        try {
            val anim = animation ?: SpringAnimation(this, property).also { animation = it }
            anim.cancel()
            anim.spring.dampingRatio = dampingRatio
            anim.spring.stiffness = stiffness
            anim.setStartValue(value)
            anim.setStartVelocity(velocity)
            anim.animateToFinalPosition(target)
        } catch (t: Throwable) {
            value = target
        }
    }

    /**
     * Bouncy press-and-release used by icons and dock buttons.
     *
     * The sprite is pushed [pressed] below rest as a velocity kick, and the spring itself
     * solves the rebound — so the overshoot and settle are physical, not keyframed.
     */
    fun bounce(pressed: Float = 0.82f, rest: Float = 1f) {
        val depth = (rest - pressed).coerceAtLeast(0.02f)
        value = rest
        animateTo(
            target = rest,
            velocity = -depth * 11f,
            dampingRatio = 0.28f,
            stiffness = 640f
        )
    }

    /**
     * Touch-down: sink fast and hold while the finger stays down. High stiffness and
     * near-critical damping so it reads as "pressed", not as a wobble.
     */
    fun pressDown(scale: Float = 0.78f) {
        animateTo(scale, velocity = -3f, dampingRatio = 0.95f, stiffness = 2400f)
    }

    /**
     * Finger up: fling the sprite back past rest. [overshootVelocity] is in units/second,
     * and at stiffness 760 (ω≈27.5 rad/s) a value of ~9 peaks around 1.13–1.16 — the
     * visible "プルン" before it settles at 1.0.
     */
    fun popUp(overshootVelocity: Float = 9f) {
        animateTo(1f, velocity = overshootVelocity, dampingRatio = 0.28f, stiffness = 760f)
    }

    /** Gesture cancelled: come back to rest without the pop. */
    fun settle() {
        animateTo(1f, dampingRatio = 0.9f, stiffness = 900f)
    }

    fun snap(v: Float) {
        try {
            animation?.cancel()
        } catch (t: Throwable) {
        }
        value = v
    }

    fun dispose() {
        try {
            animation?.cancel()
        } catch (t: Throwable) {
        }
        animation = null
    }
}

@Composable
fun rememberSpringFloat(initial: Float = 0f): SpringFloat {
    val spring = remember { SpringFloat(initial) }
    DisposableEffect(spring) {
        onDispose { spring.dispose() }
    }
    return spring
}

/**
 * Multi-band wobble for "jelly" surfaces: three springs with different stiffness are
 * summed, which reads as a soft liquid ripple rather than a single bounce.
 */
class JellySpring(private val bands: Int = 3) {

    private val springs = List(bands) { SpringFloat(0f) }

    val offset: Float
        get() {
            var sum = 0f
            springs.forEachIndexed { i, s ->
                val weight = 1f / (i + 1).toFloat()
                sum += s.value * weight
            }
            return sum
        }

    fun hit(strength: Float) {
        springs.forEachIndexed { i, s ->
            val dir = if (i % 2 == 0) 1f else -1f
            val stiffness = 420f + i * 260f
            // A velocity kick toward the target, released at zero: the sum of three
            // out-of-phase springs reads as a liquid ripple that keeps wobbling.
            s.animateTo(
                0f,
                velocity = strength * dir * (1f - i * 0.22f) * 26f,
                dampingRatio = 0.20f + i * 0.06f,
                stiffness = stiffness
            )
        }
    }

    fun dispose() = springs.forEach { it.dispose() }
}

@Composable
fun rememberJelly(): JellySpring {
    val jelly = remember { JellySpring() }
    DisposableEffect(jelly) {
        onDispose { jelly.dispose() }
    }
    return jelly
}
