package com.f3tch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Renders the shipped mark from the actual VectorDrawable at the sizes the
 * system uses it, so the arc geometry is checked against a picture rather
 * than against arithmetic done by hand.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = F3tchApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class MarkRenderTest {

    @Test
    fun `mark renders at every size the system uses it`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        render(context, com.f3tch.core.designsystem.R.drawable.ic_f3tch_mark, "mark-shipped.png")
        render(context, com.f3tch.core.designsystem.R.drawable.ic_mark_cand_a, "mark-cand-a.png")
        render(context, com.f3tch.core.designsystem.R.drawable.ic_mark_cand_b, "mark-cand-b.png")
        render(context, com.f3tch.core.designsystem.R.drawable.ic_mark_cand_c, "mark-cand-c.png")
    }

    private fun render(context: android.content.Context, resId: Int, name: String) {
        val drawable = ContextCompat.getDrawable(context, resId)
        assertNotNull("drawable $name failed to inflate", drawable)
        requireNotNull(drawable)

        // 192px launcher, 108px adaptive grid, 72px bubble, 24px status bar.
        val sizes = intArrayOf(192, 108, 72, 48, 24)
        val gap = 16
        val width = sizes.sum() + gap * (sizes.size + 1)
        val height = sizes.max() + gap * 2

        val sheet = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.parseColor("#FF101012"))

        var x = gap
        for (size in sizes) {
            val top = gap + (sizes.max() - size) / 2
            drawable.setBounds(x, top, x + size, top + size)
            drawable.draw(canvas)
            x += size + gap
        }

        val dir = File("build/design-renders").apply { mkdirs() }
        File(dir, name).outputStream().use {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
