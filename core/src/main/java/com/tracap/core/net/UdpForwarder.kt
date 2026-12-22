package com.tracap.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.channels.DatagramChannel

/**
 * Forwards UDP datagrams captured from the TUN interface to their real
 * destination and relays the response back. Used for DNS and other UDP flows
 * (QUIC is detected but not decrypted — see [QuicDetector]).
 */
class UdpForwarder(private val protect: (DatagramSocket) -> Boolean = { true }) {

    data class Response(val data: ByteArray, val from: InetSocketAddress) {
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }

    /** Send [payload] to [destAddress]:[destPort] and wait up to [timeoutMs] for a reply. */
    suspend fun forward(
        destAddress: String,
        destPort: Int,
        payload: ByteArray,
        timeoutMs: Int = 5_000,
    ): Response? = withContext(Dispatchers.IO) {
        val channel = DatagramChannel.open()
        try {
            protect(channel.socket())
            channel.socket().soTimeout = timeoutMs
            val target = InetSocketAddress(InetAddress.getByName(destAddress), destPort)
            channel.connect(target)
            channel.socket().send(DatagramPacket(payload, payload.size, target))
            val buf = ByteArray(65_535)
            val reply = DatagramPacket(buf, buf.size)
            channel.socket().receive(reply)
            Response(buf.copyOf(reply.length), target)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { channel.close() }
        }
    }
}
