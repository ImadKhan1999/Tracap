package com.tracap.core.net

import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/** Original endpoints of a TCP connection that the VPN redirected to the local proxy. */
class Flow(
    val sourceAddress: String,
    val sourcePort: Int,
    val destAddress: String,
    val destPort: Int,
) {
    private val lock = Object()
    private var prefix: ByteArrayOutputStream? = ByteArrayOutputStream()
    private var ended = false

    /**
     * Records the first bytes the app sends. The proxy classifies the connection from this copy,
     * so its socket is still unread when it is handed to the TLS stack.
     */
    fun onClientBytes(data: ByteArray, offset: Int, length: Int) = synchronized(lock) {
        val buffer = prefix ?: return@synchronized
        val room = MAX_PREFIX - buffer.size()
        if (room > 0) buffer.write(data, offset, minOf(room, length))
        lock.notifyAll()
    }

    /** The app will send nothing more; wakes anyone waiting for a prefix. */
    fun onClientEnd() = synchronized(lock) {
        ended = true
        lock.notifyAll()
    }

    /** Waits until at least [count] bytes arrived, the app stopped sending, or [timeoutMs] passed. */
    fun awaitPrefix(count: Int, timeoutMs: Long): ByteArray = synchronized(lock) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (!ended && (prefix?.size() ?: count) < count) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            lock.wait(left)
        }
        prefix?.toByteArray() ?: ByteArray(0)
    }

    /** Stops recording once the connection has been classified. */
    fun releasePrefix() = synchronized(lock) { prefix = null }

    companion object {
        /** One maximum-size TLS record, which is enough for any ClientHello we need to read. */
        const val MAX_PREFIX = 16 * 1024 + 5
    }
}

/** Maps the local port of each VPN-to-proxy socket to the connection it carries. */
class FlowTable {
    private val flows = ConcurrentHashMap<Int, Flow>()

    fun register(localPort: Int, flow: Flow) { flows[localPort] = flow }
    fun find(localPort: Int): Flow? = flows[localPort]
    fun remove(localPort: Int, flow: Flow) { flows.remove(localPort, flow) }
}
