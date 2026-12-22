package com.tracap.core.net

/**
 * Detects HTTP/3 (QUIC) traffic on UDP:443. QUIC payloads are encrypted end to end
 * and cannot be MITM-decoded without the endpoint keys, so Tracap labels these flows
 * (and can optionally block UDP:443 to force a TLS/HTTP-2 fallback the proxy can read).
 */
object QuicDetector {

    /** Long-header QUIC packets set the high bit; the next 7 bits carry the version-specific type. */
    fun isLikelyQuic(udp: UdpHeader, payload: ByteArray): Boolean {
        if (udp.destPort != 443 && udp.sourcePort != 443) return false
        if (payload.isEmpty()) return false
        val first = payload[0].toInt() and 0xFF
        // Long header form (bit 0x80 set) with fixed bit (0x40) is a QUIC Initial/Handshake/0-RTT.
        return (first and 0x80) != 0 && (first and 0x40) != 0
    }

    data class QuicFlow(val sni: String?, val version: String, val isInitial: Boolean)

    /** Best-effort extraction of QUIC version from a long-header packet. */
    fun describe(payload: ByteArray): QuicFlow? {
        if (payload.size < 5 || payload[0].toInt() and 0x80 == 0) return null
        val version = (0..3).joinToString("") { "%02x".format(payload[1 + it]) }
        return QuicFlow(sni = null, version = version, isInitial = (payload[0].toInt() and 0x30) == 0x00)
    }
}
