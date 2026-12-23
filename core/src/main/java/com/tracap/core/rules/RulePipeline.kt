package com.tracap.core.rules

import com.tracap.data.model.BreakpointStage
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import com.tracap.data.model.RewriteTarget
import com.tracap.data.model.TriggerActionType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Orchestrates the full traffic-manipulation pipeline for each exchange, in order:
 * access control -> map remote -> rewrite -> script -> breakpoint (request), and
 * map local / mock short-circuits. On the response leg: rewrite -> script ->
 * triggers -> breakpoint (response), with cookie tracking throughout.
 */
@Singleton
class RulePipeline @Inject constructor(
    val accessControl: AccessControl,
    val rewriteEngine: RewriteEngine,
    val scriptEngine: ScriptEngine,
    val breakpointEngine: BreakpointEngine,
    val mockEngine: MockEngine,
    val mapLocal: MapLocal,
    val mapRemote: MapRemote,
    val triggerEngine: TriggerEngine,
    val cookieManager: CookieManager,
) {
    /** Returns a short-circuit response (mock or map-local) if one applies, else null. */
    fun mockResponse(entry: TrafficEntry): TrafficEntry? =
        mapLocal.resolve(entry) ?: mockEngine.match(entry)

    /**
     * Whether any rule could change this exchange's response. If not, the response can be
     * streamed to the app as it arrives instead of being buffered.
     */
    fun mayModifyResponse(entry: TrafficEntry): Boolean =
        rewriteEngine.all().any { it.enabled && it.target in RESPONSE_TARGETS } ||
            scriptEngine.hasScript() ||
            breakpointEngine.breaksResponse(entry) ||
            triggerEngine.all().any { it.enabled && it.action == TriggerActionType.AUTO_BREAKPOINT }

    suspend fun onRequest(entry: TrafficEntry): TrafficEntry {
        if (!accessControl.isAllowed(entry)) {
            return entry.copy(state = TrafficState.FAILED, statusCode = 403, statusMessage = "Blocked by Tracap")
        }
        var e = mapRemote.rewrite(entry)
        e = rewriteEngine.applyRequest(e)
        if (scriptEngine.hasScript()) e = scriptEngine.onRequest(e)
        return breakpointEngine.interceptRequest(e) ?: e.copy(state = TrafficState.FAILED, statusMessage = "Dropped")
    }

    suspend fun onResponse(entry: TrafficEntry): TrafficEntry {
        var e = rewriteEngine.applyResponse(entry)
        if (scriptEngine.hasScript()) e = scriptEngine.onResponse(e)

        // Cookie tracking from Set-Cookie headers (side effect handled by observers).
        cookieManager.fromResponse(e)

        // Evaluate triggers; an AUTO_BREAKPOINT trigger forces a response pause.
        val fired = triggerEngine.evaluate(e)
        if (fired.any { triggerEngine.isAutoBreakpoint(it) }) {
            e = breakpointEngine.forcePause(e, BreakpointStage.RESPONSE) ?: e
        } else {
            e = breakpointEngine.interceptResponse(e) ?: e
        }
        return e
    }

    private companion object {
        val RESPONSE_TARGETS =
            setOf(RewriteTarget.RESPONSE_HEADER, RewriteTarget.RESPONSE_BODY, RewriteTarget.STATUS_CODE)
    }
}
