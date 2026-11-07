package com.f3tch.feature.overlay.internal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws the real bubble at its shipped size over both a light and a dark
 * backdrop, because the bubble is never seen on its own: it sits on top of
 * whoever else's app the user is in, and has to read against a white document
 * and a dark video equally.
 *
 * The size assertion is the important half. The drawn disc is deliberately
 * below the 48dp minimum target, and the only thing that keeps this from
 * being an accessibility regression is the invisible margin the view claims
 * around itself. A later change that shrinks the view without keeping that
 * margin should fail here rather than ship.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
class BubbleRenderTest {

    private val noop = object : BubbleView.Callbacks {
        override fun onMove(x: Int, y: Int) = Unit
        override fun currentPosition(): Pair<Int, Int> = 0 to 0
        override fun bounds() = RectF(0f, 0f, 1080f, 2340f)
        override fun onTap() = Unit
        override fun onLongPress() = Unit
        override fun onSettled(onRightEdge: Boolean, verticalFraction: Float) = Unit
    }

    @Test
    fun `touch target stays at or above 48dp while the disc is 36dp`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val density = context.resources.displayMetrics.density
        val view = measured(bubble(context))

        val targetDp = view.measuredWidth / density
        assertTrue(
            "bubble target is ${targetDp}dp, below the 48dp minimum",
            targetDp >= 48f,
        )
        assertTrue(
            "the drawn disc should be smaller than the target, or the margin is pointless",
            BubbleView.BUBBLE_DP < targetDp,
        )
    }

    @Test
    fun `render the bubble over light and dark content`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val view = measured(bubble(context)).also { it.layout(0, 0, it.measuredWidth, it.measuredHeight) }

        val pad = 24
        val w = view.measuredWidth * 2 + pad * 3
        val h = view.measuredHeight + pad * 2
        val sheet = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)

        canvas.drawColor(Color.parseColor("#FFF4F2EF"))
        canvas.drawRect(
            w / 2f, 0f, w.toFloat(), h.toFloat(),
            Paint().apply { color = Color.parseColor("#FF14120F") },
        )

        listOf(pad.toFloat(), w / 2f + pad).forEach { dx ->
            canvas.save()
            canvas.translate(dx, pad.toFloat())
            view.draw(canvas)
            canvas.restore()
        }

        val dir = File("build/design-renders").apply { mkdirs() }
        File(dir, "bubble-shipped.png").outputStream().use {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun measured(view: View): View = view.apply {
        val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        measure(spec, spec)
    }

    private fun bubble(context: Context) = BubbleView(
        context,
        ContextCompat.getDrawable(context, com.f3tch.core.designsystem.R.drawable.ic_f3tch_mark),
        noop,
    )
}
