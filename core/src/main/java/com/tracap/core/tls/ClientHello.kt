package com.tracap.core.tls

/** The parts of a TLS ClientHello needed to decide how to treat a connection. */
data class ClientHello(val serverName: String?, val alpn: List<String>) {

    /** gRPC and similar clients speak HTTP/2 only; the proxy decodes HTTP/1.1. */
    val acceptsHttp1: Boolean get() = alpn.isEmpty() || "http/1.1" in alpn

    companion object {
        /** Total size of the first TLS record, or null when [data] does not start a handshake. */
        fun recordLength(data: ByteArray): Int? {
            if (data.size < 5 || data[0].toInt() != 0x16 || data[1].toInt() != 3) return null
            return 5 + u16(data, 3)
        }

        fun parse(data: ByteArray): ClientHello? = runCatching {
            if (recordLength(data) == null || data[5].toInt() != 1) return null
            var p = 5 + 4 + 2 + 32
            p += 1 + (data[p].toInt() and 0xFF)
            p += 2 + u16(data, p)
            p += 1 + (data[p].toInt() and 0xFF)
            if (p + 2 > data.size) return ClientHello(null, emptyList())
            val end = minOf(p + 2 + u16(data, p), data.size)
            p += 2
            var name: String? = null
            val alpn = ArrayList<String>()
            while (p + 4 <= end) {
                val type = u16(data, p)
                val length = u16(data, p + 2)
                p += 4
                if (p + length > end) break
                when (type) {
                    0 -> if (length > 5) name = String(data, p + 5, u16(data, p + 3), Charsets.US_ASCII)
                    16 -> {
                        var q = p + 2
                        while (q < p + length) {
                            val size = data[q].toInt() and 0xFF
                            alpn += String(data, q + 1, size, Charsets.US_ASCII)
                            q += 1 + size
                        }
                    }
                }
                p += length
            }
            ClientHello(name?.lowercase(), alpn)
        }.getOrNull()

        private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)
    }
}
