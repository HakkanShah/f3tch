package com.f3tch.feature.overlay.internal

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The floating bubble.
 *
 * ### Hand-drawn rather than Compose
 *
 * The bubble is a 52dp circle that has to track a finger exactly. Putting it in
 * Compose would mean a composition and a recomposition-driven layout for every
 * touch move; here `onDraw` is a rounded rect, a glyph and two strokes, and
 * movement is a window-params update with no view invalidation at all. On the
 * one surface where the user is physically holding on, that difference is
 * visible.
 *
 * ### Gesture handling
 *
 * A tap and a drag are distinguished by the standard touch slop, not by a
 * timeout: anything else makes a quick flick either lose the tap or start a
 * drag the user did not ask for. On release, the horizontal velocity decides
 * which edge the bubble flies to — throw it right and it goes right, even if
 * it was released nearer the left edge. That matches how everyone expects a
 * thrown object to behave, and is why [Spring] takes the release velocity.
 */
@SuppressLint("ViewConstructor")
internal class BubbleView(
    context: Context,
    private val iconDrawable: Drawable?,
    private val callbacks: Callbacks,
) : View(context) {

    interface Callbacks {
        /** Window position changed and should be applied to layout params. */
        fun onMove(x: Int, y: Int)

        /** Current window position, so the view can start from truth. */
        fun currentPosition(): Pair<Int, Int>

        /** Bounds the bubble may occupy: screen size minus insets. */
        fun bounds(): RectF

        fun onTap()
        fun onLongPress()

        /** Settled on an edge; persist the resting place. */
        fun onSettled(onRightEdge: Boolean, verticalFraction: Float)
    }

    /**
     * Honours the user's touch-feedback preference.
     *
     * The bubble vibrated on long-press and on tap regardless of it, because
     * the preference existed in settings and had never been read anywhere.
     */
    @Volatile
    var hapticsEnabled: Boolean = true

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }
    private val rect = RectF()

    private var velocityTracker: VelocityTracker? = null
    private val springX = Spring(stiffness = 700f, dampingRatio = 1f)
    private val springY = Spring(stiffness = 520f, dampingRatio = 1f)

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false
    private var downAtMillis = 0L
    private var longPressFired = false
    private var pressed = false

    private val longPressRunnable = Runnable {
        if (!dragging && !longPressFired) {
            longPressFired = true
            if (hapticsEnabled) {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            }
            callbacks.onLongPress()
        }
    }

    init {
        // The bubble sits over arbitrary content, so its own colours are fixed
        // rather than theme-derived: a translucent dark disc with a lit top
        // edge reads on both a white document and a dark video.
        fillPaint.color = FILL_COLOR
        hairlinePaint.color = HAIRLINE_COLOR
        specularPaint.color = SPECULAR_COLOR
        isClickable = true
        isFocusable = false
        contentDescription = "f3tch search"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = ((BUBBLE_DP + 2f * TOUCH_SLOP_DP) * density).toInt()
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        // The view is larger than the bubble: the difference is the invisible
        // touch margin, so the disc is drawn inset by it rather than filling
        // the view.
        val inset = TOUCH_SLOP_DP * density + hairlinePaint.strokeWidth / 2f
        rect.set(inset, inset, width - inset, height - inset)
        val radius = rect.width() / 2f

        // Pressed state is a scale on the canvas, not a layout change: no
        // measure/layout pass, no window update.
        if (pressed) {
            val s = PRESSED_SCALE
            canvas.save()
            canvas.scale(s, s, width / 2f, height / 2f)
        }

        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        canvas.drawRoundRect(rect, radius, radius, hairlinePaint)
        // Specular arc across the top only — the lit-bevel cue, drawn as a
        // stroke rather than a gradient fill.
        canvas.drawArc(rect, 200f, 140f, false, specularPaint)

        iconDrawable?.let { icon ->
            val iconSize = (ICON_DP * density).toInt()
            val left = (width - iconSize) / 2
            val top = (height - iconSize) / 2
            icon.setBounds(left, top, left + iconSize, top + iconSize)
            icon.draw(canvas)
        }

        if (pressed) canvas.restore()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                springX.stop()
                springY.stop()
                val (x, y) = callbacks.currentPosition()
                startX = x
                startY = y
                downRawX = event.rawX
                downRawY = event.rawY
                downAtMillis = SystemClock.uptimeMillis()
                dragging = false
                longPressFired = false
                pressed = true
                invalidate()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                postDelayed(longPressRunnable, longPressTimeout)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && hypot(dx, dy) > touchSlop) {
                    dragging = true
                    removeCallbacks(longPressRunnable)
                    pressed = false
                    invalidate()
                }
                if (dragging) {
                    val bounds = callbacks.bounds()
                    val nx = (startX + dx).coerceIn(bounds.left, bounds.right - width)
                    val ny = (startY + dy).coerceIn(bounds.top, bounds.bottom - height)
                    callbacks.onMove(nx.toInt(), ny.toInt())
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                pressed = false
                invalidate()
                val tracker = velocityTracker
                tracker?.addMovement(event)
                tracker?.computeCurrentVelocity(1000) // px/s
                val vx = tracker?.xVelocity ?: 0f
                val vy = tracker?.yVelocity ?: 0f
                recycleTracker()

                if (!dragging) {
                    if (!longPressFired) {
                        if (hapticsEnabled) {
                            performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        }
                        callbacks.onTap()
                    }
                    return true
                }
                settleToEdge(vx, vy)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                pressed = false
                invalidate()
                recycleTracker()
                if (dragging) settleToEdge(0f, 0f)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /**
     * Flies the bubble to the nearer edge, or the edge it was thrown at.
     *
     * The velocity test comes first: a deliberate throw should win over
     * proximity. [FLING_VELOCITY_PX_S] is the threshold above which a gesture
     * counts as a throw rather than a reposition.
     */
    private fun settleToEdge(velocityX: Float, velocityY: Float) {
        val bounds = callbacks.bounds()
        val (currentX, currentY) = callbacks.currentPosition()
        val centerX = currentX + width / 2f
        val midpoint = bounds.centerX()

        val toRight = when {
            abs(velocityX) > FLING_VELOCITY_PX_S -> velocityX > 0
            else -> centerX > midpoint
        }
        val targetX = if (toRight) bounds.right - width - EDGE_MARGIN_PX * density else bounds.left + EDGE_MARGIN_PX * density

        // Vertical: project the fling a little, then clamp. A throw upward
        // should carry upward, but the bubble must stay reachable.
        val projectedY = currentY + velocityY * FLING_PROJECTION_SECONDS
        val targetY = projectedY.coerceIn(bounds.top, bounds.bottom - height)

        var latestX = currentX.toFloat()
        var latestY = currentY.toFloat()

        springX.animateTo(
            from = currentX.toFloat(),
            to = targetX,
            initialVelocity = velocityX,
            onUpdate = { v ->
                latestX = v
                callbacks.onMove(v.toInt(), latestY.toInt())
            },
            onEnd = { reportSettled(toRight, latestY, bounds) },
        )
        springY.animateTo(
            from = currentY.toFloat(),
            to = targetY,
            initialVelocity = velocityY,
            onUpdate = { v ->
                latestY = v
                callbacks.onMove(latestX.toInt(), v.toInt())
            },
        )
    }

    private fun reportSettled(onRightEdge: Boolean, y: Float, bounds: RectF) {
        val usableHeight = (bounds.height() - height).coerceAtLeast(1f)
        val fraction = ((y - bounds.top) / usableHeight).coerceIn(0f, 1f)
        callbacks.onSettled(onRightEdge, fraction)
    }

    private fun recycleTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        springX.stop()
        springY.stop()
        recycleTracker()
        super.onDetachedFromWindow()
    }

    internal companion object {
        /**
         * 36dp, down from 52dp — a little over half the area.
         *
         * The bubble sits on top of someone else's app all day, so its job is
         * to be findable without being in the way, and at 52dp it read as a
         * system button someone had left behind. 36dp is still a comfortable
         * target because the view also claims [TOUCH_SLOP_DP] of invisible
         * margin around itself, putting the real target back above 48dp
         * without the ink to match.
         */
        const val BUBBLE_DP = 36f

        /**
         * Invisible touch margin. Shrinking the drawn bubble below the 48dp
         * minimum target would be an accessibility regression if the touchable
         * area shrank with it, so it does not.
         */
        const val TOUCH_SLOP_DP = 7f

        private const val ICON_DP = 19f
        private const val EDGE_MARGIN_PX = 6f
        private const val PRESSED_SCALE = 0.92f

        /** Above this, a release is a throw rather than a reposition. */
        private const val FLING_VELOCITY_PX_S = 900f

        /** How far a vertical fling is allowed to carry. */
        private const val FLING_PROJECTION_SECONDS = 0.12f

        // Fixed, content-independent colours: see the init block.
        private const val FILL_COLOR = 0xE6161412.toInt()
        private const val HAIRLINE_COLOR = 0x33FFFFFF
        private const val SPECULAR_COLOR = 0x4DFFFFFF
    }
}
