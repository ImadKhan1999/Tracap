package com.tracap.data.model

/** Bandwidth-shaping / latency-injection configuration. */
data class ThrottleConfig(
    val enabled: Boolean = false,
    val downloadKbps: Int = 0,
    val uploadKbps: Int = 0,
    val latencyMs: Int = 0,
    val jitterMs: Int = 0,
    val packetLossPercent: Int = 0,
) {
    companion object {
        val DISABLED = ThrottleConfig()
        val REGULAR_3G = ThrottleConfig(true, downloadKbps = 780, uploadKbps = 330, latencyMs = 100)
        val GOOD_2G = ThrottleConfig(true, downloadKbps = 150, uploadKbps = 50, latencyMs = 300)
    }
}
