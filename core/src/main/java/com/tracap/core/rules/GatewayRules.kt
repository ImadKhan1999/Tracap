package com.tracap.core.rules

import com.tracap.data.model.RuleMatcher
import com.tracap.data.model.TrafficEntry
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Gateway routing: direct matching traffic to a specific upstream egress (e.g. a
 * named network interface or upstream proxy profile) while other traffic uses the default.
 */
class GatewayRules {

    data class Route(
        val id: Long,
        val matcher: RuleMatcher,
        val gatewayProfile: String,
        val enabled: Boolean = true,
    )

    private val routes = CopyOnWriteArrayList<Route>()
    fun setRoutes(list: List<Route>) { routes.clear(); routes.addAll(list) }
    fun add(route: Route) = routes.add(route)
    fun all(): List<Route> = routes.toList()

    /** Returns the gateway profile that should carry [entry], or null for default. */
    fun routeFor(entry: TrafficEntry): String? =
        routes.firstOrNull { it.enabled && RuleMatching.matches(it.matcher, entry) }?.gatewayProfile
}
