package com.f3tch.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.f3tch.feature.settings.InAppIndexingScreen

/**
 * Two destinations.
 *
 * Deliberately shallow: everything about configuring a search tool belongs on
 * one screen, and the only thing that earns its own is in-app indexing —
 * because it needs several screens' worth of disclosure and an app picker,
 * and burying the rest behind navigation would hide the status information
 * that makes an indexer auditable.
 */
@Composable
fun F3tchNavHost() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Route.HOME,
        // A short slide, not a cross-fade: the user should be able to tell
        // they moved somewhere they can come back from.
        enterTransition = {
            slideInHorizontally(animationSpec = tween(220)) { it / 6 } + fadeIn(tween(160))
        },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(160)) },
        popExitTransition = {
            slideOutHorizontally(animationSpec = tween(200)) { it / 6 } + fadeOut(tween(140))
        },
    ) {
        composable(Route.HOME) {
            HomeScreen(onOpenInAppIndexing = { navController.navigate(Route.IN_APP) })
        }
        composable(Route.IN_APP) {
            InAppIndexingScreen(onBack = { navController.popBackStack() })
        }
    }
}

private object Route {
    const val HOME = "home"
    const val IN_APP = "in_app_indexing"
}
