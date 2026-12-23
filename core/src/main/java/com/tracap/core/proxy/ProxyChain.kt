package com.tracap.core.proxy

import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Forwards intercepted traffic through an upstream proxy (HTTP CONNECT, SOCKS5,
 * or a Tor SOCKS endpoint) for corporate or privacy setups. When [UpstreamProxy.NONE]
 * is configured, a direct socket is opened.
 */
class ProxyChain {

    sealed interface UpstreamProxy {
        data object None : UpstreamProxy
        data class Http(val host: String, val port: Int, val user: String? = null, val pass: String? = null) : UpstreamProxy
        data class Socks5(val host: String, val port: Int, val user: String? = null, val pass: String? = null) : UpstreamProxy
        /** Convenience: a local Tor SOCKS5 listener (default 127.0.0.1:9050). */
        data class Tor(val host: String = "127.0.0.1", val port: Int = 9050) : UpstreamProxy
    }

    @Volatile var upstream: UpstreamProxy = UpstreamProxy.None

    /**
     * Open a connection to [targetHost]:[targetPort] honoring the configured upstream. A direct
     * connection uses [resolvedAddress] when known, so it reaches the server the app chose.
     */
    fun connect(
        targetHost: String, targetPort: Int, resolvedAddress: String? = null, connectTimeoutMs: Int = 15_000,
    ): Socket {
        return when (val up = upstream) {
            is UpstreamProxy.None -> Socket().apply {
                connect(InetSocketAddress(resolvedAddress ?: targetHost, targetPort), connectTimeoutMs)
                tcpNoDelay = true
            }
            is UpstreamProxy.Http -> httpConnect(up.host, up.port, targetHost, targetPort, up.user, up.pass, connectTimeoutMs)
            is UpstreamProxy.Socks5 -> socks5(up.host, up.port, targetHost, targetPort, up.user, up.pass, connectTimeoutMs)
            is UpstreamProxy.Tor -> socks5(up.host, up.port, targetHost, targetPort, null, null, connectTimeoutMs)
        }
    }

    private fun httpConnect(
        proxyHost: String, proxyPort: Int, host: String, port: Int,
        user: String?, pass: String?, timeout: Int,
    ): Socket {
        val socket = Socket().apply { connect(InetSocketAddress(proxyHost, proxyPort), timeout) }
        val out: OutputStream = socket.getOutputStream()
        val sb = StringBuilder("CONNECT $host:$port HTTP/1.1\r\nHost: $host:$port\r\n")
        if (user != null) {
            val token = org.bouncycastle.util.encoders.Base64.toBase64String("$user:${pass ?: ""}".toByteArray())
            sb.append("Proxy-Authorization: Basic $token\r\n")
        }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1)); out.flush()
        val input = socket.getInputStream()
        val statusLine = readLine(input)
        if (!statusLine.contains(" 200 ")) { socket.close(); error("Upstream HTTP proxy refused: $statusLine") }
        while (readLine(input).isNotEmpty()) { /* drain headers */ }
        return socket
    }

    private fun socks5(
        proxyHost: String, proxyPort: Int, host: String, port: Int,
        user: String?, pass: String?, timeout: Int,
    ): Socket {
        val socket = Socket().apply { connect(InetSocketAddress(proxyHost, proxyPort), timeout) }
        val out = socket.getOutputStream()
        val input = DataInputStream(socket.getInputStream())
        // Greeting: offer no-auth (0x00) and user/pass (0x02) when credentials present.
        if (user != null) out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02)) else out.write(byteArrayOf(0x05, 0x01, 0x00))
        out.flush()
        val ver = input.readByte(); val method = input.readByte()
        require(ver.toInt() == 0x05) { "Bad SOCKS version" }
        if (method.toInt() == 0x02 && user != null) {
            val u = user.toByteArray(); val p = (pass ?: "").toByteArray()
            out.write(byteArrayOf(0x01, u.size.toByte())); out.write(u)
            out.write(byteArrayOf(p.size.toByte())); out.write(p); out.flush()
            input.readByte(); val status = input.readByte()
            require(status.toInt() == 0) { "SOCKS5 auth failed" }
        }
        val hostBytes = host.toByteArray()
        out.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()))
        out.write(hostBytes)
        out.write(byteArrayOf((port ushr 8).toByte(), port.toByte())); out.flush()
        val reply = ByteArray(4); input.readFully(reply)
        require(reply[1].toInt() == 0) { "SOCKS5 connect failed (code ${reply[1]})" }
        when (reply[3].toInt()) {
            0x01 -> input.skipBytes(4)
            0x03 -> input.skipBytes(input.readByte().toInt() and 0xFF)
            0x04 -> input.skipBytes(16)
        }
        input.skipBytes(2)
        return socket
    }

    private fun readLine(input: java.io.InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }
}
