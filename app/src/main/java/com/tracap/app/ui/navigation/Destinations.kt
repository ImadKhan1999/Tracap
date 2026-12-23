package com.tracap.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/** All navigation routes in the app. */
object Routes {
    const val HOME = "home"
    const val TRAFFIC = "traffic"
    const val TRAFFIC_DETAIL = "traffic/{id}"
    const val REPEATER = "repeater"
    const val COMPOSER = "composer"
    const val DNS = "dns"
    const val DIFF = "diff"
    const val HIGHLIGHT = "highlight"
    const val SESSIONS = "sessions"
    const val SETTINGS = "settings"
    const val REWRITE = "rewrite"
    const val MOCK = "mock"
    const val BREAKPOINT = "breakpoint"
    const val SCRIPT = "script"
    const val APP_FILTER = "app_filter"
    const val CERTIFICATE = "certificate"
    const val ROOT_TOOLS = "root_tools"

    fun trafficDetail(id: Long) = "traffic/$id"
}

/** Bottom-navigation top-level destinations. */
enum class TopLevelDestination(val route: String, val label: String, val icon: ImageVector) {
    HOME(Routes.HOME, "Home", Icons.Filled.Home),
    TRAFFIC(Routes.TRAFFIC, "Traffic", Icons.Filled.List),
    REPEATER(Routes.REPEATER, "Repeater", Icons.Filled.Replay),
    DNS(Routes.DNS, "DNS", Icons.Filled.Dns),
    SETTINGS(Routes.SETTINGS, "Settings", Icons.Filled.Settings),
}
