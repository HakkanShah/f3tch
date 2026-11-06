package com.f3tch.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.f3tch.core.designsystem.theme.F3tchTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * The in-app surface: onboarding, settings, and a full-screen search.
 *
 * The overlay is the product; this activity is where it gets configured and
 * where search still works when the overlay permission has not been granted.
 *
 * Edge-to-edge with transparent system bars, which is mandatory from API 35 —
 * the framework stops honouring `statusBarColor` there, so drawing behind the
 * bars is the only way to control the result.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.Transparent.value.toInt(), Color.Transparent.value.toInt()),
            navigationBarStyle = SystemBarStyle.auto(Color.Transparent.value.toInt(), Color.Transparent.value.toInt()),
        )
        super.onCreate(savedInstanceState)
        setContent { F3tchApp() }
    }
}

@Composable
private fun F3tchApp() {
    F3tchTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            F3tchNavHost()
        }
    }
}
