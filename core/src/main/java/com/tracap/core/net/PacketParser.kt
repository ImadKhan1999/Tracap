package com.tracap.core.net

import java.net.InetAddress

/** Parses raw IPv4/IPv6 packets and their TCP/UDP transport headers. */
class PacketParser {

    fun parseIp(packet: ByteArray, length: Int = packet.size): IpHeader? {
        if (length < 1) return null
        return when (packet[0].toInt() and 0xF0 ushr 4) {
            4 -> parseIpv4(packet, length)
            6 -> parseIpv6(packet, length)
            else -> null
        }
    }

    private fun parseIpv4(p: ByteArray, length: Int): IpHeader? {
        if (length < 20) return null
        val ihl = (p[0].toInt() and 0x0F) * 4
        val totalLength = u16(p, 2)
        val protocol = p[9].toInt() and 0xFF
        val src = ipv4(p, 12)
        val dst = ipv4(p, 16)
        return IpHeader(4, protocol, src, dst, ihl, totalLength, ihl)
    }

    private fun parseIpv6(p: ByteArray, length: Int): IpHeader? {
        if (length < 40) return null
        val payloadLength = u16(p, 4)
        val nextHeader = p[6].toInt() and 0xFF
        val src = ipv6(p, 8)
        val dst = ipv6(p, 24)
        return IpHeader(6, nextHeader, src, dst, 40, payloadLength + 40, 40)
    }

    fun parseTcp(p: ByteArray, offset: Int, length: Int = p.size): TcpHeader? {
        if (length - offset < 20) return null
        val dataOffset = ((p[offset + 12].toInt() and 0xF0) ushr 4) * 4
        return TcpHeader(
            sourcePort = u16(p, offset),
            destPort = u16(p, offset + 2),
            sequence = u32(p, offset + 4),
            ackNumber = u32(p, offset + 8),
            flags = p[offset + 13].toInt() and 0x3F,
            windowSize = u16(p, offset + 14),
            dataOffset = dataOffset,
            payloadOffset = offset + dataOffset,
        )
    }

    fun parseUdp(p: ByteArray, offset: Int, length: Int = p.size): UdpHeader? {
        if (length - offset < 8) return null
        return UdpHeader(
            sourcePort = u16(p, offset),
            destPort = u16(p, offset + 2),
            length = u16(p, offset + 4),
            payloadOffset = offset + 8,
        )
    }

    private fun ipv4(p: ByteArray, at: Int) = "${p[at].toInt() and 0xFF}.${p[at + 1].toInt() and 0xFF}." +
        "${p[at + 2].toInt() and 0xFF}.${p[at + 3].toInt() and 0xFF}"

    private fun ipv6(p: ByteArray, at: Int): String =
        runCatching { InetAddress.getByAddress(p.copyOfRange(at, at + 16)).hostAddress ?: "" }.getOrDefault("")

    private fun u16(p: ByteArray, at: Int) = ((p[at].toInt() and 0xFF) shl 8) or (p[at + 1].toInt() and 0xFF)
    private fun u32(p: ByteArray, at: Int): Long =
        ((p[at].toLong() and 0xFF) shl 24) or ((p[at + 1].toLong() and 0xFF) shl 16) or
            ((p[at + 2].toLong() and 0xFF) shl 8) or (p[at + 3].toLong() and 0xFF)
}
