package com.f3tch.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.f3tch.feature.settings.HistoryScreen
import com.f3tch.feature.settings.InAppIndexingScreen

/**
 * The app shell: three tabs, plus one pushed screen.
 *
 * ### Why tabs at all, when there used to be one screen
 *
 * One screen was right while f3tch only had settings on it. It is not right
 * now that there is a history worth keeping and a search surface worth
 * opening the app for: a single scroll made the search box share a page with
 * eleven source toggles, so neither read as the main thing.
 *
 * ### Why in-app indexing is still pushed, not a tab
 *
 * It needs several screens of disclosure and an app picker, and it is reached
 * from the card that explains what it does. A tab would offer it to people
 * who have no idea what it is.
 */
@Composable
fun F3tchNavHost() {
    val navController = rememberNavController()
    var tab by remember { mutableStateOf(F3tchTab.HOME) }
    // The bar sits above the gesture bar; content is inset past both.
    val barInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    NavHost(
        navController = navController,
        startDestination = Route.SHELL,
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
        composable(Route.SHELL) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        // Both tabs stay composed behind the switch rather
                        // than being torn down: the search pipeline keeps a
                        // warm AppSearch session, and rebuilding it on every
                        // tab change would cost the first query of each visit.
                        F3tchTab.HOME, F3tchTab.SETTINGS -> HomeScreen(
                            showSettings = tab == F3tchTab.SETTINGS,
                            onOpenInAppIndexing = { navController.navigate(Route.IN_APP) },
                        )

                        F3tchTab.HISTORY -> HistoryScreen(
                            onRunSearch = { tab = F3tchTab.HOME },
                            contentPadding = PaddingValues(
                                top = WindowInsets.safeDrawing.asPaddingValues()
                                    .calculateTopPadding() + 12.dp,
                                bottom = 24.dp,
                            ),
                        )
                    }
                }
                F3tchBottomBar(
                    current = tab,
                    onSelect = { tab = it },
                    modifier = Modifier.padding(bottom = barInset),
                )
            }
        }
        composable(Route.IN_APP) {
            InAppIndexingScreen(onBack = { navController.popBackStack() })
        }
    }
}

private object Route {
    const val SHELL = "shell"
    const val IN_APP = "in_app_indexing"
}
