package com.tracap.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.vpn.CaptureStats
import com.tracap.core.vpn.DnsCaptureSink
import com.tracap.core.vpn.VpnManager
import com.tracap.core.vpn.VpnState
import com.tracap.data.dao.TrafficDao
import com.tracap.data.model.Protocol
import com.tracap.data.repository.TrafficRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ProtocolBreakdown(val protocol: Protocol, val count: Int)

@HiltViewModel
class HomeViewModel @Inject constructor(
    val vpnManager: VpnManager,
    private val repository: TrafficRepository,
    private val dnsSink: DnsCaptureSink,
) : ViewModel() {

    val state: StateFlow<VpnState> = vpnManager.state
    val stats: StateFlow<CaptureStats> = vpnManager.stats

    val topHosts: StateFlow<List<TrafficDao.HostCount>> =
        repository.topHosts(8).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val protocolBreakdown: StateFlow<List<ProtocolBreakdown>> =
        repository.observeRecent(1000)
            .map { entries ->
                entries.groupingBy { it.protocol }.eachCount()
                    .map { ProtocolBreakdown(it.key, it.value) }
                    .sortedByDescending { it.count }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dnsCount: StateFlow<Int> =
        dnsSink.dns.map { it.size }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
}
