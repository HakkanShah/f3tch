package com.f3tch

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.f3tch.feature.overlay.OverlayService
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Exercises the overlay service's lifecycle.
 *
 * The service is where f3tch does its least testable work — window manager
 * calls, a foreground notification with a special-use type, Compose hosted
 * outside an Activity — and it is also the part a user cannot debug for
 * themselves when it silently fails to appear.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = F3tchApplication::class)
class OverlayServiceTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `service reaches onCreate without throwing when overlay permission is absent`() {
        // The common real-world case: the user flips the switch before
        // granting "display over other apps". The service must stop cleanly,
        // not crash the process.
        val controller = Robolectric.buildService(OverlayService::class.java).create()
        assertThat(controller.get()).isNotNull()
        controller.destroy()
    }

    @Test
    fun `service handles a toggle intent without throwing`() {
        val intent = Intent(context, OverlayService::class.java)
            .setAction(OverlayService.ACTION_TOGGLE_PANEL)
        val controller = Robolectric.buildService(OverlayService::class.java, intent)
            .create()
            .startCommand(0, 0)
        assertThat(controller.get()).isNotNull()
        controller.destroy()
    }

    @Test
    fun `stop action does not throw`() {
        val intent = Intent(context, OverlayService::class.java)
            .setAction(OverlayService.ACTION_STOP)
        val controller = Robolectric.buildService(OverlayService::class.java, intent)
            .create()
            .startCommand(0, 0)
        controller.destroy()
    }

    @Test
    fun `start helper enqueues a foreground service start`() {
        OverlayService.start(context)
        val started = shadowOf(context as android.app.Application).nextStartedService
        assertThat(started).isNotNull()
        assertThat(started.component?.className).isEqualTo(OverlayService::class.java.name)
    }
}
