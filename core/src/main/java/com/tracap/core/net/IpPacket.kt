package com.tracap.core.net

/** Transport protocol numbers used in IP headers. */
object IpProto {
    const val TCP = 6
    const val UDP = 17
    const val ICMP = 1
    const val ICMPV6 = 58
}

/** Parsed IP packet header fields plus a view of the transport payload. */
data class IpHeader(
    val version: Int,
    val protocol: Int,
    val sourceAddress: String,
    val destAddress: String,
    val headerLength: Int,
    val totalLength: Int,
    val payloadOffset: Int,
)

/** Parsed TCP segment header. */
data class TcpHeader(
    val sourcePort: Int,
    val destPort: Int,
    val sequence: Long,
    val ackNumber: Long,
    val flags: Int,
    val windowSize: Int,
    val dataOffset: Int,
    val payloadOffset: Int,
) {
    val fin get() = flags and 0x01 != 0
    val syn get() = flags and 0x02 != 0
    val rst get() = flags and 0x04 != 0
    val psh get() = flags and 0x08 != 0
    val ack get() = flags and 0x10 != 0
}

/** Parsed UDP datagram header. */
data class UdpHeader(
    val sourcePort: Int,
    val destPort: Int,
    val length: Int,
    val payloadOffset: Int,
)
