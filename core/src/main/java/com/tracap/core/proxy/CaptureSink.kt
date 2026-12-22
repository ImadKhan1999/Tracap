package com.tracap.core.proxy

import com.tracap.data.model.TrafficEntry

/** Receives reconstructed request/response exchanges from the proxy for persistence/UI. */
fun interface CaptureSink {
    suspend fun onExchange(entry: TrafficEntry)
}
