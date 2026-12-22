package com.tracap.core.net

import com.tracap.data.model.ConnectionInfo
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks the state of a single TCP connection reconstructed from the TUN stream.
 * This is a user-space connection record used to pair VPN-captured segments with
 * the local proxy socket that services them; it is not a full TCP/IP stack.
 */
class TcpConnection(
    val info: ConnectionInfo,
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    enum class State { SYN_RECEIVED, ESTABLISHED, FIN_WAIT, CLOSING, CLOSED }

    @Volatile var state: State = State.SYN_RECEIVED
        private set

    private val bytesUp = AtomicLong(0)
    private val bytesDown = AtomicLong(0)
    @Volatile var lastActivityMs: Long = createdAtMs; private set

    val key: String get() = "${info.sourceAddress}:${info.sourcePort}->${info.destAddress}:${info.destPort}"

    fun onSegment(header: TcpHeader, payloadSize: Int) {
        lastActivityMs = System.currentTimeMillis()
        if (payloadSize > 0) bytesUp.addAndGet(payloadSize.toLong())
        when {
            header.rst -> state = State.CLOSED
            header.fin && state == State.ESTABLISHED -> state = State.FIN_WAIT
            header.fin && state == State.FIN_WAIT -> state = State.CLOSING
            header.ack && state == State.SYN_RECEIVED -> state = State.ESTABLISHED
            header.ack && state == State.CLOSING -> state = State.CLOSED
        }
    }

    fun recordDownstream(size: Int) {
        bytesDown.addAndGet(size.toLong())
        lastActivityMs = System.currentTimeMillis()
    }

    fun close() { state = State.CLOSED }

    val isClosed: Boolean get() = state == State.CLOSED
    val uploadedBytes: Long get() = bytesUp.get()
    val downloadedBytes: Long get() = bytesDown.get()

    fun isIdle(timeoutMs: Long, now: Long = System.currentTimeMillis()): Boolean =
        now - lastActivityMs > timeoutMs
}
