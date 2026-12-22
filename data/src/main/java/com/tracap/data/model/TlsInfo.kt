package com.tracap.data.model

/** TLS handshake metadata captured during interception. */
data class TlsInfo(
    val negotiatedVersion: String = "",
    val cipherSuite: String = "",
    val sni: String? = null,
    val alpn: String? = null,
    val certificateChain: List<CertSummary> = emptyList(),
    val pinningDetected: Boolean = false,
) {
    data class CertSummary(
        val subject: String,
        val issuer: String,
        val notBefore: Long,
        val notAfter: Long,
        val sha256Fingerprint: String,
    )
}
