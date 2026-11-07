package com.f3tch

import android.app.Application
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.f3tch.ui.MainActivity
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Does the app actually start?
 *
 * This runs the real `F3tchApplication` and therefore the real Hilt graph, so
 * it catches the whole class of failure that unit tests on individual classes
 * cannot: a missing binding, an eager singleton that throws, a manifest entry
 * pointing at a class that cannot be constructed, a theme the activity cannot
 * inflate.
 *
 * It exists because the first two builds of f3tch were shipped without ever
 * being launched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = F3tchApplication::class)
class StartupTest {

    @Test
    fun `application starts and builds its dependency graph`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertThat(app).isInstanceOf(F3tchApplication::class.java)
    }

    @Test
    fun `main activity reaches resumed without crashing`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertThat(activity.isFinishing).isFalse()
            }
        }
    }
}
