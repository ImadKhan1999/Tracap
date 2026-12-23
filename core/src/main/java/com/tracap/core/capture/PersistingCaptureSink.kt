package com.tracap.core.capture

import com.tracap.core.proxy.CaptureSink
import com.tracap.core.vpn.VpnManager
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import com.tracap.data.repository.TrafficRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/** Persists each reconstructed exchange and updates live capture stats. */
@Singleton
class PersistingCaptureSink @Inject constructor(
    private val repository: TrafficRepository,
    private val vpnManager: VpnManager,
) : CaptureSink {

    private val sessionLock = Mutex()

    override suspend fun onExchange(entry: TrafficEntry) {
        // Serialized so that simultaneous first exchanges do not each start a session.
        val sessionId = sessionLock.withLock {
            repository.activeSession()?.id ?: repository.startSession("Capture")
        }
        repository.save(entry.copy(sessionId = sessionId))
        vpnManager.updateStats { stats ->
            stats.copy(
                totalRequests = stats.totalRequests + 1,
                bytesUp = stats.bytesUp + entry.requestSize,
                bytesDown = stats.bytesDown + entry.responseSize,
                errors = stats.errors + if (entry.statusCode >= 400 || entry.state == TrafficState.FAILED) 1 else 0,
            )
        }
    }
}
