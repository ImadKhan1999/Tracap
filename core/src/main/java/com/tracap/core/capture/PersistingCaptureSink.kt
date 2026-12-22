package com.tracap.core.capture

import com.tracap.core.proxy.CaptureSink
import com.tracap.core.vpn.VpnManager
import com.tracap.data.model.TrafficEntry
import com.tracap.data.repository.TrafficRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Persists each reconstructed exchange and updates live capture stats. */
@Singleton
class PersistingCaptureSink @Inject constructor(
    private val repository: TrafficRepository,
    private val vpnManager: VpnManager,
) : CaptureSink {

    override suspend fun onExchange(entry: TrafficEntry) {
        val sessionId = repository.activeSession()?.id ?: repository.startSession("Capture")
        repository.save(entry.copy(sessionId = sessionId))
        vpnManager.updateStats { stats ->
            stats.copy(
                totalRequests = stats.totalRequests + 1,
                bytesUp = stats.bytesUp + entry.requestSize,
                bytesDown = stats.bytesDown + entry.responseSize,
                errors = stats.errors + if (entry.statusCode >= 400) 1 else 0,
            )
        }
    }
}
