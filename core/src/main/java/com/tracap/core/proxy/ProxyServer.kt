package com.tracap.core.proxy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local TCP server that accepts connections redirected by the VPN/iptables layer and
 * dispatches each to an [HttpProxyHandler]. Connections use blocking I/O and can stay open for
 * a long time, so they get their own threads instead of the bounded shared IO dispatcher.
 */
class ProxyServer(
    private val handlerFactory: (Executor) -> HttpProxyHandler,
    private val bindAddress: String = "127.0.0.1",
    var port: Int = 0,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var executor: ExecutorService? = null
    private val clients = ConcurrentHashMap.newKeySet<Socket>()

    val isRunning: Boolean get() = running.get()
    val boundPort: Int get() = serverSocket?.localPort ?: port

    fun start(): Int {
        if (running.getAndSet(true)) return boundPort
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(bindAddress, port), 512)
        serverSocket = socket
        port = socket.localPort
        val threads = Executors.newCachedThreadPool()
        executor = threads
        val serverScope = CoroutineScope(SupervisorJob() + threads.asCoroutineDispatcher())
        scope = serverScope
        val handler = handlerFactory(threads)
        serverScope.launch { acceptLoop(socket, serverScope, handler) }
        return port
    }

    private fun acceptLoop(socket: ServerSocket, serverScope: CoroutineScope, handler: HttpProxyHandler) {
        while (serverScope.isActive && running.get()) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            serverScope.launch {
                clients += client
                try { handler.handle(client) } finally { clients -= client }
            }
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope?.cancel()
        scope = null
        // Blocking reads only end when their socket is closed.
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        executor?.shutdown()
        executor = null
    }
}
