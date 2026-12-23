package com.tracap.core.net

/** Builds IPv4 packets (with checksums) to be written to the TUN interface. */
class PacketBuilder(private val mtu: Int) {

    val buffer = ByteArray(mtu)
    private var ipId = 0

    /** Room for TCP payload in one packet without TCP options. */
    val maxTcpPayload: Int get() = mtu - IP_HEADER - TCP_HEADER

    /** Writes a TCP segment into [buffer] and returns its length; [fillPayload] copies the payload in. */
    fun tcp(
        srcIp: Int, srcPort: Int, dstIp: Int, dstPort: Int,
        seq: Int, ack: Int, flags: Int, window: Int,
        options: ByteArray = NO_OPTIONS,
        payloadLength: Int = 0,
        fillPayload: (ByteArray, Int) -> Unit = { _, _ -> },
    ): Int {
        val tcpHeader = TCP_HEADER + options.size
        val total = IP_HEADER + tcpHeader + payloadLength
        ipHeader(IpProto.TCP, srcIp, dstIp, total, fragment = DONT_FRAGMENT, id = 0)
        val t = IP_HEADER
        put16(t, srcPort); put16(t + 2, dstPort)
        put32(t + 4, seq); put32(t + 8, ack)
        buffer[t + 12] = ((tcpHeader / 4) shl 4).toByte()
        buffer[t + 13] = flags.toByte()
        put16(t + 14, window)
        put16(t + 16, 0); put16(t + 18, 0)
        options.copyInto(buffer, t + TCP_HEADER)
        fillPayload(buffer, t + tcpHeader)
        val length = tcpHeader + payloadLength
        put16(t + 16, finish(pseudoHeader(srcIp, dstIp, IpProto.TCP, length) + sum(buffer, t, length)))
        return total
    }

    /** Emits a UDP datagram, split into IP fragments when it does not fit the MTU. */
    fun udp(
        srcIp: Int, srcPort: Int, dstIp: Int, dstPort: Int,
        payload: ByteArray, payloadLength: Int, emit: (ByteArray, Int) -> Unit,
    ) {
        val length = UDP_HEADER + payloadLength
        val datagram = ByteArray(length)
        datagram[0] = (srcPort ushr 8).toByte(); datagram[1] = srcPort.toByte()
        datagram[2] = (dstPort ushr 8).toByte(); datagram[3] = dstPort.toByte()
        datagram[4] = (length ushr 8).toByte(); datagram[5] = length.toByte()
        payload.copyInto(datagram, UDP_HEADER, 0, payloadLength)
        var checksum = finish(pseudoHeader(srcIp, dstIp, IpProto.UDP, length) + sum(datagram, 0, length))
        if (checksum == 0) checksum = 0xFFFF
        datagram[6] = (checksum ushr 8).toByte(); datagram[7] = checksum.toByte()

        ipId = (ipId + 1) and 0xFFFF
        val maxFragment = (mtu - IP_HEADER) and 7.inv()
        var offset = 0
        while (offset < length) {
            val size = if (length - offset <= mtu - IP_HEADER) length - offset else maxFragment
            val more = if (offset + size < length) MORE_FRAGMENTS else 0
            ipHeader(IpProto.UDP, srcIp, dstIp, IP_HEADER + size, fragment = more or (offset / 8), id = ipId)
            datagram.copyInto(buffer, IP_HEADER, offset, offset + size)
            emit(buffer, IP_HEADER + size)
            offset += size
        }
    }

    private fun ipHeader(protocol: Int, src: Int, dst: Int, total: Int, fragment: Int, id: Int) {
        buffer[0] = 0x45; buffer[1] = 0
        put16(2, total); put16(4, id); put16(6, fragment)
        buffer[8] = 64; buffer[9] = protocol.toByte()
        put16(10, 0)
        put32(12, src); put32(16, dst)
        put16(10, finish(sum(buffer, 0, IP_HEADER)))
    }

    private fun put16(at: Int, v: Int) {
        buffer[at] = (v ushr 8).toByte(); buffer[at + 1] = v.toByte()
    }

    private fun put32(at: Int, v: Int) { put16(at, v ushr 16); put16(at + 2, v) }

    companion object {
        const val IP_HEADER = 20
        const val TCP_HEADER = 20
        const val UDP_HEADER = 8
        private const val DONT_FRAGMENT = 0x4000
        private const val MORE_FRAGMENTS = 0x2000
        private val NO_OPTIONS = ByteArray(0)

        private fun pseudoHeader(src: Int, dst: Int, protocol: Int, length: Int): Long =
            (src ushr 16).toLong() + (src and 0xFFFF) + (dst ushr 16) + (dst and 0xFFFF) + protocol + length

        fun sum(data: ByteArray, offset: Int, length: Int): Long {
            var total = 0L
            var i = offset
            val end = offset + length
            while (i + 1 < end) {
                total += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
                i += 2
            }
            if (i < end) total += (data[i].toInt() and 0xFF) shl 8
            return total
        }

        fun finish(total: Long): Int {
            var s = total
            while (s ushr 16 != 0L) s = (s and 0xFFFF) + (s ushr 16)
            return s.toInt().inv() and 0xFFFF
        }
    }
}
