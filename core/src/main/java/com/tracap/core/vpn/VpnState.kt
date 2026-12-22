package com.tracap.core.vpn

/** Lifecycle state of the capture/VPN engine, surfaced to the UI. */
enum class VpnState { IDLE, STARTING, RUNNING, STOPPING, ERROR }

/** Live capture statistics shown on the dashboard. */
data class CaptureStats(
    val totalRequests: Int = 0,
    val activeConnections: Int = 0,
    val bytesUp: Long = 0,
    val bytesDown: Long = 0,
    val errors: Int = 0,
)
