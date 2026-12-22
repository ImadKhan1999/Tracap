package com.tracap.data.model

/** User-configurable capture behaviour. */
data class CaptureConfig(
    val sslDecryptEnabled: Boolean = true,
    val captureWebSocket: Boolean = true,
    val maxBodySizeBytes: Long = 10 * 1024 * 1024,
    val perAppFilterEnabled: Boolean = false,
    /** Package names allowed through the capture when [perAppFilterEnabled]. Empty = all. */
    val allowedPackages: Set<String> = emptySet(),
    val blockedPackages: Set<String> = emptySet(),
    val throttle: ThrottleConfig = ThrottleConfig.DISABLED,
    val useRootCapture: Boolean = false,
)
