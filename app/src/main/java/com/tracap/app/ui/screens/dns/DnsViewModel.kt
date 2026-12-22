package com.tracap.app.ui.screens.dns

import androidx.lifecycle.ViewModel
import com.tracap.core.vpn.DnsCaptureSink
import com.tracap.data.model.DnsRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class DnsViewModel @Inject constructor(private val sink: DnsCaptureSink) : ViewModel() {
    val dns: StateFlow<List<DnsRecord>> = sink.dns
    val quic: StateFlow<List<DnsCaptureSink.QuicFlow>> = sink.quic
    fun clear() = sink.clear()
}
