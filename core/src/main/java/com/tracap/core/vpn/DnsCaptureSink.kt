package com.tracap.core.vpn

import com.tracap.data.model.DnsRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Collects DNS resolutions and QUIC flow observations for the DNS screen. */
@Singleton
class DnsCaptureSink @Inject constructor() {

    data class QuicFlow(val host: String, val version: String, val timestampMs: Long = System.currentTimeMillis())

    private val _dns = MutableStateFlow<List<DnsRecord>>(emptyList())
    val dns: StateFlow<List<DnsRecord>> = _dns

    private val _quic = MutableStateFlow<List<QuicFlow>>(emptyList())
    val quic: StateFlow<List<QuicFlow>> = _quic

    fun onDnsQuery(record: DnsRecord) {
        _dns.value = (_dns.value + record).takeLast(500)
    }

    fun onQuicFlow(host: String, version: String) {
        _quic.value = (_quic.value + QuicFlow(host, version)).takeLast(200)
    }

    fun clear() { _dns.value = emptyList(); _quic.value = emptyList() }
}
