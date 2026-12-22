package com.tracap.core.throttle

import com.tracap.data.model.ThrottleConfig
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Applies bandwidth shaping and latency injection to a byte stream according to a
 * [ThrottleConfig]. Both a global config and per-rule overrides are supported.
 */
class NetworkThrottler(@Volatile var config: ThrottleConfig = ThrottleConfig.DISABLED) {

    /** Suspends to simulate configured latency + jitter before a transfer begins. */
    suspend fun applyLatency(override: ThrottleConfig? = null) {
        val c = override ?: config
        if (!c.enabled) return
        val jitter = if (c.jitterMs > 0) Random.nextInt(-c.jitterMs, c.jitterMs + 1) else 0
        val total = (c.latencyMs + jitter).coerceAtLeast(0)
        if (total > 0) delay(total.toLong())
    }

    /** Returns true if this packet/chunk should be dropped under the configured loss rate. */
    fun shouldDrop(override: ThrottleConfig? = null): Boolean {
        val c = override ?: config
        if (!c.enabled || c.packetLossPercent <= 0) return false
        return Random.nextInt(100) < c.packetLossPercent
    }

    /** Suspend long enough that [bytes] at the configured rate takes realistic time. */
    suspend fun pace(bytes: Int, download: Boolean, override: ThrottleConfig? = null) {
        val c = override ?: config
        if (!c.enabled) return
        val kbps = if (download) c.downloadKbps else c.uploadKbps
        if (kbps <= 0) return
        val bitsPerMs = kbps.toDouble() // kbps = kilobits/sec = bits/ms
        val requiredMs = (bytes * 8) / bitsPerMs
        if (requiredMs >= 1) delay(requiredMs.toLong())
    }
}
