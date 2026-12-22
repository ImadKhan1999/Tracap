package com.tracap.core.net

import java.util.concurrent.ConcurrentHashMap

/** Thread-safe registry of active [TcpConnection]s keyed by 4-tuple. */
class ConnectionTracker(private val idleTimeoutMs: Long = 60_000) {

    private val connections = ConcurrentHashMap<String, TcpConnection>()

    fun getOrCreate(connection: TcpConnection): TcpConnection =
        connections.getOrPut(connection.key) { connection }

    fun get(key: String): TcpConnection? = connections[key]

    fun remove(key: String) { connections.remove(key) }

    fun active(): List<TcpConnection> = connections.values.toList()

    val activeCount: Int get() = connections.size

    /** Drops connections that are closed or idle beyond the timeout; returns removed count. */
    fun sweep(now: Long = System.currentTimeMillis()): Int {
        var removed = 0
        val it = connections.entries.iterator()
        while (it.hasNext()) {
            val conn = it.next().value
            if (conn.isClosed || conn.isIdle(idleTimeoutMs, now)) { it.remove(); removed++ }
        }
        return removed
    }

    fun clear() = connections.clear()
}
