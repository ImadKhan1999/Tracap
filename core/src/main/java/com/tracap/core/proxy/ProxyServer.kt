package com.tracap.core.proxy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local TCP server that accepts connections redirected by the VPN/iptables layer and
 * dispatches each to an [HttpProxyHandler] on an IO coroutine.
 */
class ProxyServer(
    private val handlerFactory: () -> HttpProxyHandler,
    private val bindAddress: String = "127.0.0.1",
    var port: Int = 0,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null

    val isRunning: Boolean get() = running.get()
    val boundPort: Int get() = serverSocket?.localPort ?: port

    fun start(): Int {
        if (running.getAndSet(true)) return boundPort
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(bindAddress, port))
        serverSocket = socket
        port = socket.localPort
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serverScope
        serverScope.launch { acceptLoop(socket, serverScope) }
        return port
    }

    private suspend fun acceptLoop(socket: ServerSocket, serverScope: CoroutineScope) {
        while (serverScope.isActive && running.get()) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            serverScope.launch {
                runCatching { handlerFactory().handle(client) }
            }
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope?.cancel()
        scope = null
    }
}
