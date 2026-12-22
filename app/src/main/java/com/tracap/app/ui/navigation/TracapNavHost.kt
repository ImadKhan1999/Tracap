package com.tracap.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.tracap.app.ui.screens.composer.ComposerScreen
import com.tracap.app.ui.screens.dns.DnsScreen
import com.tracap.app.ui.screens.diff.DiffScreen
import com.tracap.app.ui.screens.highlight.HighlightRulesScreen
import com.tracap.app.ui.screens.home.HomeScreen
import com.tracap.app.ui.screens.repeater.RepeaterScreen
import com.tracap.app.ui.screens.sessions.SessionsScreen
import com.tracap.app.ui.screens.settings.SettingsScreen
import com.tracap.app.ui.screens.traffic.TrafficDetailScreen
import com.tracap.app.ui.screens.traffic.TrafficListScreen

@Composable
fun TracapNavHost(navController: NavHostController) {
    NavHost(navController = navController, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(navController) }
        composable(Routes.TRAFFIC) { TrafficListScreen(navController) }
        composable(
            Routes.TRAFFIC_DETAIL,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { backStack ->
            TrafficDetailScreen(
                entryId = backStack.arguments?.getLong("id") ?: 0L,
                navController = navController,
            )
        }
        composable(Routes.REPEATER) { RepeaterScreen(navController) }
        composable(Routes.COMPOSER) { ComposerScreen(navController) }
        composable(Routes.DNS) { DnsScreen(navController) }
        composable(Routes.DIFF) { DiffScreen(navController) }
        composable(Routes.HIGHLIGHT) { HighlightRulesScreen(navController) }
        composable(Routes.SESSIONS) { SessionsScreen(navController) }
        composable(Routes.SETTINGS) { SettingsScreen(navController) }
    }
}
