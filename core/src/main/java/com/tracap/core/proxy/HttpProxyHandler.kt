package com.tracap.core.proxy

import com.tracap.core.net.Flow
import com.tracap.core.net.FlowTable
import com.tracap.core.rules.RulePipeline
import com.tracap.core.throttle.NetworkThrottler
import com.tracap.core.tls.ClientHello
import com.tracap.core.tls.TlsInterceptor
import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import kotlinx.coroutines.CancellationException
import org.bouncycastle.tls.TlsException
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException

/**
 * Handles one client connection. Connections redirected by the VPN are looked up in [flows] to
 * learn their real destination, classified by their first bytes, and then either decoded as
 * HTTP(S) or relayed untouched. Clients may also use the server as an explicit HTTP proxy.
 */
class HttpProxyHandler(
    private val flows: FlowTable,
    private val tls: TlsInterceptor,
    private val proxyChain: ProxyChain,
    private val throttler: NetworkThrottler,
    private val pipeline: RulePipeline,
    private val sink: CaptureSink,
    private val policy: InterceptPolicy,
    private val executor: Executor,
    private val appOf: (Flow) -> String? = { null },
) {
    /** Where a connection goes. [address] is the IP the app dialled, when known. */
    private data class Target(val host: String, val port: Int, val address: String?, val app: String?)

    private class Upstream(val host: String, val port: Int, val secure: Boolean, val socket: Socket, raw: Socket) :
        Closeable {
        private val transport = raw
        val input: InputStream = BufferedInputStream(socket.getInputStream(), 16 * 1024)
        val output: OutputStream = BufferedOutputStream(socket.getOutputStream(), 16 * 1024)
        override fun close() {
            runCatching { socket.close() }
            runCatching { transport.close() }
        }
    }

    suspend fun handle(client: Socket) {
        try {
            client.tcpNoDelay = true
            val flow = flows.find(client.port)
            if (flow != null) handleFlow(client, flow) else handleExplicit(client)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Connection-level failures are expected on teardown.
        } finally {
            runCatching { client.close() }
        }
    }

    private suspend fun handleFlow(client: Socket, flow: Flow) {
        val app = appOf(flow)
        val target = Target(flow.destAddress, flow.destPort, flow.destAddress, app)
        // Some protocols wait for the server to speak first; do not hold those up.
        val patience = if (flow.destPort in WEB_PORTS) IDLE_TIMEOUT_MS.toLong() else 500L
        val first = flow.awaitPrefix(1, patience)
        when {
            first.isEmpty() -> relay(client, flow, target, null)
            first[0].toInt() == 0x16 -> {
                val size = ClientHello.recordLength(flow.awaitPrefix(5, 5_000))
                val hello = size?.let { ClientHello.parse(flow.awaitPrefix(minOf(it, Flow.MAX_PREFIX), 5_000)) }
                val name = hello?.serverName
                if (hello != null && name != null && hello.acceptsHttp1 && policy.shouldDecrypt(app, name)) {
                    flow.releasePrefix()
                    serveTls(client, target.copy(host = name))
                } else {
                    relay(client, flow, target, name)
                }
            }
            looksLikeHttp(flow.awaitPrefix(8, 1_000)) -> {
                flow.releasePrefix()
                serveHttp(client, target, secure = false)
            }
            else -> relay(client, flow, target, null)
        }
    }

    /** Explicit proxy mode: absolute-form HTTP requests, or CONNECT followed by TLS. */
    private suspend fun handleExplicit(client: Socket) {
        client.soTimeout = IDLE_TIMEOUT_MS
        // Read byte by byte: nothing after a CONNECT head may be consumed before the TLS handshake.
        val head = HttpWire.readHead(client.getInputStream()) ?: return
        if (!head.startLine.startsWith("CONNECT ")) {
            serveHttp(client, Target("", 80, null, null), secure = false, firstHead = head)
            return
        }
        val authority = head.startLine.split(' ')[1]
        val target = Target(hostOf(authority), portOf(authority) ?: 443, null, null)
        client.getOutputStream().apply { write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); flush() }
        if (policy.shouldDecrypt(null, target.host)) serveTls(client, target) else tunnel(client, target, "https")
    }

    private suspend fun serveTls(client: Socket, target: Target) {
        client.soTimeout = HANDSHAKE_TIMEOUT_MS
        val secure = tls.serverSocketFor(target.host, client)
        try {
            secure.startHandshake()
        } catch (e: IOException) {
            onNoRequest(target, e, heldMs = 0)
            return
        }
        serveHttp(secure, target, secure = true)
    }

    /**
     * A decrypted connection ended before any request. Clients that refuse our certificate may
     * send a TLS alert, close politely, or just drop the connection.
     */
    private suspend fun onNoRequest(target: Target, cause: IOException?, heldMs: Long) {
        if (cause is SocketTimeoutException) return
        if (cause != null && isTlsFailure(cause)) policy.onRejected(target.app, target.host)
        else if (!policy.onUnused(target.app, target.host, heldMs)) return
        reportRejected(target, cause)
    }

    private suspend fun reportRejected(target: Target, cause: IOException?) = sink.report(
        entry(target, "https", "CONNECT", "", Protocol.TCP).copy(
            state = TrafficState.FAILED,
            statusMessage = "App rejected the Tracap certificate; its traffic will pass through undecrypted" +
                cause?.message?.let { " ($it)" }.orEmpty(),
        ),
    )

    /** Serves HTTP/1.1 requests on one client connection until either side is done. */
    private suspend fun serveHttp(client: Socket, target: Target, secure: Boolean, firstHead: HttpHead? = null) {
        val input = BufferedInputStream(client.getInputStream(), 16 * 1024)
        val output = BufferedOutputStream(client.getOutputStream(), 16 * 1024)
        var upstream: Upstream? = null
        var next = firstHead
        var served = 0
        val opened = System.nanoTime()
        try {
            while (true) {
                client.soTimeout = IDLE_TIMEOUT_MS
                var failure: IOException? = null
                val head = next ?: try {
                    HttpWire.readHead(input)
                } catch (e: IOException) {
                    failure = e
                    null
                }
                next = null
                if (head == null) {
                    if (served == 0 && secure) onNoRequest(target, failure, (System.nanoTime() - opened) / 1_000_000)
                    return
                }
                if (served++ == 0 && secure) policy.onDecrypted(target.app, target.host)
                upstream = exchange(client, input, output, head, target, secure, upstream) ?: return
            }
        } finally {
            upstream?.close()
        }
    }

    /**
     * Runs one request/response exchange. Returns the upstream connection when both sides can be
     * reused for another request, or null when the client connection should end.
     */
    private suspend fun exchange(
        client: Socket, input: InputStream, output: OutputStream, head: HttpHead,
        target: Target, secure: Boolean, previous: Upstream?,
    ): Upstream? {
        var upstream = previous
        var keepUpstream = false
        var current: TrafficEntry? = null
        try {
            val parts = head.startLine.split(' ')
            if (parts.size != 3) return null
            val method = parts[0]
            var path = parts[1]
            var authority = head.header("Host")
            if (path.startsWith("http://", true)) {
                val rest = path.substring(7)
                authority = rest.substringBefore('/')
                path = "/" + rest.substringAfter('/', "")
            }
            val host = if (secure || authority.isNullOrEmpty()) target.host else hostOf(authority)
            val port = if (target.address == null && !secure) authority?.let(::portOf) ?: 80 else target.port
            if (head.headerHas("Expect", "100-continue")) {
                output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray()); output.flush()
            }

            val framing = HttpWire.requestFraming(head)
            val bodyStream = HttpWire.body(input, framing)
            val buffered = HttpWire.readUpTo(bodyStream, MAX_BUFFERED_BODY)
            val complete = buffered.size < MAX_BUFFERED_BODY
            val original = entry(
                target.copy(host = host, port = port), if (secure) "https" else "http", method, path,
                if (parts[2] == "HTTP/1.0") Protocol.HTTP_1_0 else Protocol.HTTP_1_1,
            ).copy(
                requestHeaders = headerMap(head.headers),
                requestBody = buffered.takeIf { it.isNotEmpty() },
                requestSize = buffered.size.toLong(),
            )
            // Bodies too large to buffer are relayed as they are, without rules.
            val request = if (complete) pipeline.onRequest(original) else original
            current = request
            val clientKeepsAlive = complete && !head.headerHas("Connection", "close") &&
                (parts[2] != "HTTP/1.0" || head.headerHas("Connection", "keep-alive"))

            if (request.state == TrafficState.FAILED) {
                val status = request.statusCode.takeIf { it > 0 } ?: 403
                respond(output, request, status, request.statusMessage)
                return null
            }
            pipeline.mockResponse(request)?.let { mocked ->
                writeBuffered(output, mocked, method, close = true)
                sink.report(mocked.copy(state = TrafficState.MOCKED, endTimeMs = System.currentTimeMillis()))
                return null
            }

            throttler.applyLatency()
            throttler.pace(buffered.size, download = false)
            val toSecure = request.scheme == "https"
            val rerouted = request.host != original.host || request.port != original.port
            val address = target.address.takeUnless { rerouted }
            val isUpgrade = head.headerHas("Connection", "upgrade") && !head.headerHas("Upgrade", "h2c")

            fun open(): Upstream {
                val raw = proxyChain.connect(request.host, request.port, address)
                return try {
                    raw.soTimeout = HANDSHAKE_TIMEOUT_MS
                    val socket = if (toSecure) tls.upstreamSocket(request.host, request.port, raw) else raw
                    socket.soTimeout = IDLE_TIMEOUT_MS
                    Upstream(request.host, request.port, toSecure, socket, raw)
                } catch (e: Exception) {
                    raw.close()
                    throw e
                }
            }

            fun send(to: Upstream) {
                val headers = requestHeaders(head, original, request, framing, complete, isUpgrade)
                HttpWire.writeHead(to.output, "${request.method} ${request.path} HTTP/1.1", headers)
            }

            val replayable = complete && method in REPLAYABLE
            val matching = upstream?.takeIf {
                replayable && it.host == request.host && it.port == request.port && it.secure == toSecure
            }
            if (matching == null) { upstream?.close(); upstream = null }

            var responseHead: HttpHead? = null
            if (matching != null) {
                // An idle connection may have been closed by the server; fall back to a new one.
                responseHead = runCatching {
                    send(matching)
                    request.requestBody?.let { matching.output.write(it) }
                    matching.output.flush()
                    HttpWire.readHead(matching.input)
                }.getOrNull()
                if (responseHead == null) { matching.close(); upstream = null }
            }
            if (responseHead == null) {
                val fresh = open()
                upstream = fresh
                send(fresh)
                if (complete) {
                    request.requestBody?.let { fresh.output.write(it) }
                } else {
                    var size = 0L
                    val rest = SequenceInputStream(ByteArrayInputStream(buffered), bodyStream)
                    HttpWire.copyBody(rest, fresh.output, framing) { _, n ->
                        size += n
                        throttler.pace(n, download = false)
                    }
                    current = request.copy(requestSize = size)
                }
                fresh.output.flush()
                responseHead = HttpWire.readHead(fresh.input) ?: throw IOException("Server closed the connection")
            }
            val server = upstream!!

            var status = statusOf(responseHead)
            while (status in 100..199 && status != 101) {
                if (status != 100) {
                    HttpWire.writeHead(output, responseHead!!.startLine, responseHead.headers); output.flush()
                }
                responseHead = HttpWire.readHead(server.input) ?: throw IOException("Server closed the connection")
                status = statusOf(responseHead)
            }
            val answer = responseHead!!
            val answered = current!!.copy(
                statusCode = status,
                statusMessage = answer.startLine.split(' ', limit = 3).getOrElse(2) { "" },
                responseHeaders = headerMap(answer.headers),
            )
            current = answered

            if (status == 101) {
                HttpWire.writeHead(output, answer.startLine, answer.headers); output.flush()
                val webSocket = head.headerHas("Upgrade", "websocket")
                sink.report(
                    answered.copy(
                        protocol = if (webSocket) Protocol.WEBSOCKET else answered.protocol,
                        state = TrafficState.COMPLETE, endTimeMs = System.currentTimeMillis(),
                    ),
                )
                client.soTimeout = 0
                server.socket.soTimeout = 0
                pump(client, input, output, server.socket, server.input, server.output)
                return null
            }

            val responseFraming = HttpWire.responseFraming(answer, method, status)
            var responseBody = HttpWire.body(server.input, responseFraming)
            val encoding = answer.header("Content-Encoding")
            val eventStream = answer.headerHas("Content-Type", "text/event-stream")
            val keepsAlive = clientKeepsAlive && responseFraming != Framing.UntilClose &&
                !answer.headerHas("Connection", "close") && !answer.startLine.startsWith("HTTP/1.0")

            if (complete && responseFraming != Framing.None && !eventStream && pipeline.mayModifyResponse(answered)) {
                val raw = HttpWire.readUpTo(responseBody, MAX_BUFFERED_BODY)
                if (raw.size < MAX_BUFFERED_BODY) {
                    val decoded = HttpWire.decode(raw, encoding, MAX_BUFFERED_BODY)
                    val dropped = if (decoded != null) setOf("content-encoding") else emptySet()
                    val final = pipeline.onResponse(
                        answered.copy(
                            responseHeaders = answered.responseHeaders.filterKeys { it.lowercase() !in dropped },
                            responseBody = decoded ?: raw,
                            responseSize = raw.size.toLong(),
                        ),
                    )
                    current = final
                    throttler.pace(raw.size, download = true)
                    writeBuffered(output, final, method, close = !keepsAlive)
                    finish(final)
                    keepUpstream = keepsAlive
                    return if (keepsAlive) server else null
                }
                responseBody = SequenceInputStream(ByteArrayInputStream(raw), responseBody)
            }

            val headers = ArrayList(answer.headers)
            if (!keepsAlive) {
                headers.removeAll { it.first.equals("Connection", true) || it.first.equals("Keep-Alive", true) }
                headers += "Connection" to "close"
            }
            HttpWire.writeHead(output, answer.startLine.replaceFirst("HTTP/1.0", "HTTP/1.1"), headers)
            output.flush()
            val captured = ByteArrayOutputStream()
            var size = 0L
            var failure: IOException? = null
            try {
                HttpWire.copyBody(responseBody, output, responseFraming) { data, n ->
                    size += n
                    val room = MAX_CAPTURED_BODY - captured.size()
                    if (room > 0) captured.write(data, 0, minOf(room, n))
                    throttler.pace(n, download = true)
                }
            } catch (e: IOException) {
                failure = e
            }
            val body = captured.toByteArray()
            finish(
                answered.copy(
                    protocol = if (eventStream) Protocol.SSE else answered.protocol,
                    responseBody = HttpWire.decode(body, encoding, MAX_CAPTURED_BODY) ?: body,
                    responseSize = size,
                ),
                failure,
            )
            keepUpstream = keepsAlive && failure == null
            return if (keepUpstream) server else null
        } catch (e: IOException) {
            val failed = current ?: return null
            if (secure && e is SSLException) policy.onRejected(target.app, target.host)
            if (failed.statusCode == 0) {
                respond(output, failed, 502, "Tracap could not reach the server: ${e.message ?: e.javaClass.simpleName}")
            } else {
                finish(failed, e)
            }
            return null
        } finally {
            if (!keepUpstream && upstream !== previous) upstream?.close()
        }
    }

    private suspend fun finish(entry: TrafficEntry, failure: IOException? = null) = sink.report(
        entry.copy(
            state = if (failure == null) TrafficState.COMPLETE else TrafficState.FAILED,
            statusMessage = failure?.let { "Interrupted: ${it.message}" } ?: entry.statusMessage,
            requestBody = entry.requestBody?.let { it.copyOf(minOf(it.size, MAX_CAPTURED_BODY)) },
            responseBody = entry.responseBody?.let { it.copyOf(minOf(it.size, MAX_CAPTURED_BODY)) },
            endTimeMs = System.currentTimeMillis(),
        ),
    )

    /** Answers the client on Tracap's own behalf and records the exchange as failed. */
    private suspend fun respond(output: OutputStream, entry: TrafficEntry, status: Int, message: String) {
        val answer = entry.copy(
            statusCode = status,
            statusMessage = message.replace(Regex("[\\r\\n]+"), " "),
            responseHeaders = mapOf("Content-Type" to "text/plain; charset=utf-8"),
            responseBody = message.toByteArray(),
        )
        finish(answer, null, TrafficState.FAILED)
        writeBuffered(output, answer.copy(statusMessage = "Tracap"), entry.method, close = true)
    }

    private suspend fun finish(entry: TrafficEntry, failure: IOException?, state: TrafficState) =
        sink.report(entry.copy(state = state, endTimeMs = System.currentTimeMillis()))

    private fun writeBuffered(output: OutputStream, e: TrafficEntry, method: String, close: Boolean = false) {
        val body = e.responseBody ?: ByteArray(0)
        val headers = headerList(e.responseHeaders).filterNotTo(ArrayList()) { it.first.lowercase() in FRAMING_HEADERS }
        if (close) {
            headers.removeAll { it.first.equals("Connection", true) }
            headers += "Connection" to "close"
        }
        if (e.statusCode != 204 && e.statusCode != 304) headers += "Content-Length" to body.size.toString()
        HttpWire.writeHead(output, "HTTP/1.1 ${e.statusCode} ${e.statusMessage}", headers)
        if (method != "HEAD" && e.statusCode != 204 && e.statusCode != 304) output.write(body)
        output.flush()
    }

    private fun requestHeaders(
        head: HttpHead, original: TrafficEntry, request: TrafficEntry, framing: Framing, complete: Boolean,
        upgrade: Boolean,
    ): List<Pair<String, String>> {
        val source = if (request.requestHeaders == original.requestHeaders) head.headers
        else headerList(request.requestHeaders)
        val headers = ArrayList<Pair<String, String>>()
        for ((name, value) in source) {
            when (name.lowercase()) {
                "expect", "proxy-connection", "proxy-authorization" -> Unit
                "content-length", "transfer-encoding" -> if (!complete) headers += name to value
                "upgrade", "http2-settings" -> if (upgrade) headers += name to value
                "connection" -> headers += name to if (upgrade) value else "keep-alive"
                // Only ask for encodings that can be shown decoded.
                "accept-encoding" -> headers += name to if (value.contains("gzip", true)) "gzip" else "identity"
                else -> headers += name to value
            }
        }
        if (headers.none { it.first.equals("Host", true) }) headers.add(0, "Host" to request.host)
        if (complete) {
            val size = request.requestBody?.size ?: 0
            if (size > 0 || framing != Framing.None || request.method in BODY_METHODS) {
                headers += "Content-Length" to size.toString()
            }
        }
        return headers
    }

    // -- Undecoded connections --

    private suspend fun relay(client: Socket, flow: Flow, target: Target, serverName: String?) {
        flow.releasePrefix()
        val named = if (serverName != null) target.copy(host = serverName) else target
        tunnel(client, named, if (serverName != null || target.port == 443) "https" else "tcp")
    }

    private suspend fun tunnel(client: Socket, target: Target, scheme: String) {
        val record = entry(target, scheme, "CONNECT", "", Protocol.TCP)
        if (!pipeline.accessControl.isAllowed(record)) {
            sink.report(record.copy(state = TrafficState.FAILED, statusMessage = "Blocked by Tracap"))
            return
        }
        val server = try {
            proxyChain.connect(target.host, target.port, target.address)
        } catch (e: IOException) {
            sink.report(
                record.copy(
                    state = TrafficState.FAILED, statusMessage = "Connection failed: ${e.message}",
                    endTimeMs = System.currentTimeMillis(),
                ),
            )
            return
        }
        client.soTimeout = 0
        val (up, down) = pump(
            client, client.getInputStream(), client.getOutputStream(),
            server, server.getInputStream(), server.getOutputStream(),
        )
        sink.report(
            record.copy(
                state = TrafficState.COMPLETE, statusMessage = "Not decrypted",
                requestSize = up, responseSize = down, endTimeMs = System.currentTimeMillis(),
            ),
        )
    }

    /** Copies both directions until both ends are finished; returns bytes sent and received. */
    private fun pump(
        a: Socket, aIn: InputStream, aOut: OutputStream, b: Socket, bIn: InputStream, bOut: OutputStream,
    ): Pair<Long, Long> {
        val up = AtomicLong()
        val down = AtomicLong()
        fun copy(from: InputStream, to: OutputStream, target: Socket, count: AtomicLong) {
            try {
                val chunk = ByteArray(16 * 1024)
                while (true) {
                    val n = from.read(chunk)
                    if (n < 0) break
                    to.write(chunk, 0, n)
                    to.flush()
                    count.addAndGet(n.toLong())
                }
                target.shutdownOutput()
            } catch (_: Exception) {
                runCatching { a.close() }
                runCatching { b.close() }
            }
        }
        val done = CountDownLatch(1)
        try {
            executor.execute { try { copy(bIn, aOut, a, down) } finally { done.countDown() } }
            copy(aIn, bOut, b, up)
            done.await()
        } finally {
            runCatching { a.close() }
            runCatching { b.close() }
        }
        return up.get() to down.get()
    }

    // -- Helpers --

    private suspend fun CaptureSink.report(entry: TrafficEntry) {
        try {
            onExchange(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Failing to record an exchange must not interrupt the app's traffic.
        }
    }

    private fun entry(target: Target, scheme: String, method: String, path: String, protocol: Protocol) = TrafficEntry(
        protocol = protocol,
        state = TrafficState.REQUESTING,
        method = method,
        scheme = scheme,
        host = target.host,
        port = target.port,
        path = path,
        startTimeMs = System.currentTimeMillis(),
        appPackage = target.app,
        remoteAddress = target.address ?: target.host,
    )

    /** The bundled TLS library reports alerts with its own exception type. */
    private fun isTlsFailure(e: IOException) = e is SSLException || e is TlsException

    private fun statusOf(head: HttpHead): Int =
        head.startLine.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("Not an HTTP response")

    private fun hostOf(authority: String): String =
        if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']')
        else authority.substringBefore(':')

    private fun portOf(authority: String): Int? = authority.substringAfterLast(']').substringAfter(':', "").toIntOrNull()

    private fun looksLikeHttp(prefix: ByteArray): Boolean {
        val text = String(prefix, Charsets.ISO_8859_1)
        return METHODS.any { m -> "$m ".let { text.startsWith(it) || (text.length >= 8 && it.startsWith(text)) } }
    }

    companion object {
        private const val IDLE_TIMEOUT_MS = 300_000
        private const val HANDSHAKE_TIMEOUT_MS = 30_000
        /** Bodies above this size are relayed without being held in memory. */
        private const val MAX_BUFFERED_BODY = 2 * 1024 * 1024
        /** Android reads database rows through a 2 MB window, so stored bodies must stay well below it. */
        const val MAX_CAPTURED_BODY = 512 * 1024
        private val WEB_PORTS = setOf(80, 443, 8080, 8443)
        private val METHODS =
            listOf("GET", "POST", "PUT", "DELETE", "HEAD", "OPTIONS", "PATCH", "TRACE", "PROPFIND", "REPORT")
        private val REPLAYABLE = setOf("GET", "HEAD", "OPTIONS", "TRACE", "PUT", "DELETE")
        private val BODY_METHODS = setOf("POST", "PUT", "PATCH")
        private val FRAMING_HEADERS = setOf("content-length", "transfer-encoding")

        /** Repeated Set-Cookie headers cannot be joined with commas, so they are kept on separate lines. */
        fun headerMap(headers: List<Pair<String, String>>): Map<String, String> {
            val map = LinkedHashMap<String, String>()
            val names = HashMap<String, String>()
            for ((name, value) in headers) {
                val key = names.getOrPut(name.lowercase()) { name }
                val separator = if (name.equals("Set-Cookie", true)) "\n" else ", "
                map[key] = map[key]?.let { it + separator + value } ?: value
            }
            return map
        }

        fun headerList(headers: Map<String, String>): List<Pair<String, String>> =
            headers.flatMap { (name, value) -> value.split('\n').map { name to it } }
    }
}
