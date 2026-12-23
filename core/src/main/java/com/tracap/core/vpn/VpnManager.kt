package com.tracap.core.vpn

import android.content.Context
import android.content.Intent
import com.tracap.data.model.CaptureConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts/stops the capture engine and exposes its lifecycle + live stats. The VPN path is
 * the default (no root); [CaptureConfig.useRootCapture] selects the iptables path instead.
 */
@Singleton
class VpnManager @Inject constructor() {

    private val _state = MutableStateFlow(VpnState.IDLE)
    val state: StateFlow<VpnState> = _state

    private val _stats = MutableStateFlow(CaptureStats())
    val stats: StateFlow<CaptureStats> = _stats

    @Volatile var config: CaptureConfig = CaptureConfig()

    /** True if the OS still requires the one-time VpnService consent dialog. */
    fun prepare(context: Context): Intent? = android.net.VpnService.prepare(context)

    fun start(context: Context, config: CaptureConfig = this.config) {
        this.config = config
        _state.value = VpnState.STARTING
        val intent = Intent(context, TracapVpnService::class.java).setAction(TracapVpnService.ACTION_START)
        context.startService(intent)
    }

    fun stop(context: Context) {
        _state.value = VpnState.STOPPING
        val intent = Intent(context, TracapVpnService::class.java).setAction(TracapVpnService.ACTION_STOP)
        context.startService(intent)
    }

    // Called by the service as it progresses.
    fun onRunning() { _state.value = VpnState.RUNNING }
    fun onStopped() { _state.value = VpnState.IDLE }
    fun onError() { _state.value = VpnState.ERROR }
    fun updateStats(transform: (CaptureStats) -> CaptureStats) = _stats.update(transform)
}
