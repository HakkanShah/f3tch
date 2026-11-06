package com.f3tch.feature.overlay.internal

import android.view.Choreographer
import kotlin.math.abs

/**
 * A critically-damped spring, stepped from the Choreographer.
 *
 * ### Why not an animator or `androidx.dynamicanimation`
 *
 * The bubble's snap-to-edge has to start from whatever velocity the user's
 * finger had when they let go. A `ValueAnimator` with an interpolator cannot
 * express that — it takes a duration and an easing curve, so a hard fling and
 * a gentle release animate identically, which reads as the app ignoring you.
 * `dynamicanimation` would do it correctly, but it is a whole dependency for
 * one spring, and it drives `View` properties rather than window layout
 * params, which is what actually has to move here.
 *
 * So: a semi-implicit Euler integration of a damped spring, stepped once per
 * frame. Critically damped (`zeta = 1`) means it arrives without overshoot —
 * the bubble must not bounce off the edge it was just thrown at.
 *
 * Stepping is driven by [Choreographer] rather than a handler loop so the
 * integration is aligned to the display's frame callbacks, with real deltas.
 */
internal class Spring(
    /** Higher is snappier. 700 settles a screen-width throw in ~250ms. */
    private val stiffness: Float = 700f,
    private val dampingRatio: Float = 1f,
    /** Stop when within this of the target, in px. */
    private val restDisplacement: Float = 0.5f,
    /** Stop when slower than this, in px/s. */
    private val restVelocity: Float = 8f,
) {
    private val choreographer = Choreographer.getInstance()

    private var value = 0f
    private var velocity = 0f
    private var target = 0f
    private var running = false
    private var lastFrameNanos = 0L

    private var onUpdate: ((Float) -> Unit)? = null
    private var onEnd: (() -> Unit)? = null

    private val frameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        if (!running) return@FrameCallback
        val dt = if (lastFrameNanos == 0L) {
            NOMINAL_FRAME_SECONDS
        } else {
            // Clamped: a dropped frame or a debugger pause must not inject a
            // huge dt and launch the bubble off screen.
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f)
                .coerceIn(MIN_FRAME_SECONDS, MAX_FRAME_SECONDS)
        }
        lastFrameNanos = frameTimeNanos
        step(dt)
        onUpdate?.invoke(value)
        if (atRest()) {
            value = target
            velocity = 0f
            onUpdate?.invoke(value)
            stop()
            onEnd?.invoke()
        } else {
            choreographer.postFrameCallback(frameCallbackRef!!)
        }
    }

    // Choreographer needs the same instance back to post again.
    private var frameCallbackRef: Choreographer.FrameCallback? = frameCallback

    /**
     * Starts (or redirects) the spring.
     *
     * Redirecting mid-flight keeps the current velocity, which is what makes
     * an interrupted gesture continue smoothly instead of restarting.
     */
    fun animateTo(
        from: Float,
        to: Float,
        initialVelocity: Float,
        onUpdate: (Float) -> Unit,
        onEnd: () -> Unit = {},
    ) {
        this.value = from
        this.target = to
        this.velocity = initialVelocity
        this.onUpdate = onUpdate
        this.onEnd = onEnd
        if (!running) {
            running = true
            lastFrameNanos = 0L
            choreographer.postFrameCallback(frameCallbackRef!!)
        }
    }

    fun stop() {
        if (!running) return
        running = false
        lastFrameNanos = 0L
        frameCallbackRef?.let(choreographer::removeFrameCallback)
    }

    val isRunning: Boolean get() = running

    private fun step(dt: Float) {
        // Semi-implicit Euler: velocity first, then position with the new
        // velocity. More stable than explicit Euler at the frame rates and
        // stiffnesses used here, and far cheaper than RK4 for the accuracy
        // a 60-120Hz UI needs.
        val damping = 2f * dampingRatio * kotlin.math.sqrt(stiffness)
        val displacement = value - target
        val acceleration = -stiffness * displacement - damping * velocity
        velocity += acceleration * dt
        value += velocity * dt
    }

    private fun atRest(): Boolean =
        abs(value - target) < restDisplacement && abs(velocity) < restVelocity

    private companion object {
        const val NOMINAL_FRAME_SECONDS = 1f / 60f
        const val MIN_FRAME_SECONDS = 1f / 240f
        const val MAX_FRAME_SECONDS = 1f / 24f
    }
}
