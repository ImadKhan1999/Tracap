package com.tracap.app.rules

import com.tracap.app.data.SettingsStore
import com.tracap.core.rules.BreakpointEngine
import com.tracap.core.rules.MockEngine
import com.tracap.core.rules.RewriteEngine
import com.tracap.core.rules.ScriptEngine
import com.tracap.core.vpn.VpnManager
import com.tracap.data.repository.RulesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the long-lived capture engines in step with what the user has saved. The rule screens write
 * to the database and the settings store; this binder observes both and pushes the current state
 * into the singleton engines the proxy already holds, so edits take effect on the next exchange
 * without restarting capture.
 */
@Singleton
class RuleEngineBinder @Inject constructor(
    private val rules: RulesRepository,
    private val rewriteEngine: RewriteEngine,
    private val mockEngine: MockEngine,
    private val breakpointEngine: BreakpointEngine,
    private val scriptEngine: ScriptEngine,
    private val settings: SettingsStore,
    private val vpnManager: VpnManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var started = false

    /** Begin observing. Safe to call more than once; only the first call has any effect. */
    fun start() {
        if (started) return
        started = true

        rules.observeRewrites().onEach { rewriteEngine.setRules(it) }.launchIn(scope)
        rules.observeMocks().onEach { mockEngine.setRules(it) }.launchIn(scope)
        rules.observeBreakpoints().onEach { breakpointEngine.setRules(it) }.launchIn(scope)

        settings.settings.onEach { s ->
            scriptEngine.setScript(s.scriptSource)
            val selected = s.selectedPackages
            vpnManager.config = vpnManager.config.copy(
                sslDecryptEnabled = s.sslDecryptEnabled,
                perAppFilterEnabled = s.perAppFilterEnabled,
                allowedPackages = if (s.filterAllowMode) selected else emptySet(),
                blockedPackages = if (s.filterAllowMode) emptySet() else selected,
            )
        }.launchIn(scope)
    }
}
