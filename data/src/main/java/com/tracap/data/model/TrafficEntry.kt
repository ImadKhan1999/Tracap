package com.tracap.data.model

/** Domain model for a single captured request/response exchange. */
data class TrafficEntry(
    val id: Long = 0,
    val sessionId: Long = 0,
    val protocol: Protocol = Protocol.UNKNOWN,
    val state: TrafficState = TrafficState.PENDING,
    val method: String = "",
    val scheme: String = "https",
    val host: String = "",
    val port: Int = 443,
    val path: String = "/",
    val statusCode: Int = 0,
    val statusMessage: String = "",
    val requestHeaders: Map<String, String> = emptyMap(),
    val responseHeaders: Map<String, String> = emptyMap(),
    val requestBody: ByteArray? = null,
    val responseBody: ByteArray? = null,
    val requestSize: Long = 0,
    val responseSize: Long = 0,
    val startTimeMs: Long = 0,
    val endTimeMs: Long = 0,
    val appPackage: String? = null,
    val applabel: String? = null,
    val remoteAddress: String = "",
) {
    val url: String get() = "$scheme://$host${portSuffix()}$path"
    val durationMs: Long get() = if (endTimeMs > startTimeMs) endTimeMs - startTimeMs else 0
    val totalSize: Long get() = requestSize + responseSize

    private fun portSuffix(): String {
        val isDefault = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
        return if (isDefault) "" else ":$port"
    }

    override fun equals(other: Any?): Boolean = this === other || (other is TrafficEntry && other.id == id)
    override fun hashCode(): Int = id.hashCode()
}
