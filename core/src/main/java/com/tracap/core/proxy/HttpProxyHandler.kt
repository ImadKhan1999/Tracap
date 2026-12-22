package com.tracap.core.proxy

import com.tracap.core.cert.CertificateManager
import com.tracap.core.protocol.HttpParseResult
import com.tracap.core.protocol.HttpParser
import com.tracap.core.rules.RulePipeline
import com.tracap.core.throttle.NetworkThrottler
import com.tracap.core.tls.TlsInterceptor
import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

/**
 * Handles a single forwarded client connection: performs the CONNECT/TLS dance for
 * HTTPS, parses the HTTP exchange, runs the rule pipeline, forwards upstream through
 * the proxy chain, and reports the reconstructed exchange to the [CaptureSink].
 */
class HttpProxyHandler(
    private val certManager: CertificateManager,
    private val tls: TlsInterceptor,
    private val proxyChain: ProxyChain,
    private val throttler: NetworkThrottler,
    private val pipeline: RulePipeline,
    private val sink: CaptureSink,
) {
    private val httpParser = HttpParser()

    suspend fun handle(client: Socket) = withContext(Dispatchers.IO) {
        try {
            client.soTimeout = 30_000
            val peekIn = client.getInputStream().buffered()
            peekIn.mark(8)
            val first = peekIn.read()
            if (first < 0) return@withContext
            peekIn.reset()
            // A leading 'C' very likely begins an HTTP CONNECT (explicit-proxy mode).
            if (first == 'C'.code) handleConnect(client, peekIn) else handlePlainHttp(client, peekIn)
        } catch (_: Exception) {
            // Connection-level failures are expected on teardown; swallow and close.
        } finally {
            runCatching { client.close() }
        }
    }

    private suspend fun handleConnect(client: Socket, input: InputStream) {
        val line = readLine(input)
        val target = line.removePrefix("CONNECT ").substringBefore(" ")
        val host = target.substringBefore(':')
        val port = target.substringAfter(':', "443").toIntOrNull() ?: 443
        while (readLine(input).isNotEmpty()) { /* drain CONNECT headers */ }
        val out = client.getOutputStream()
        out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); out.flush()

        val clientTls = tls.serverSocketFor(host, client)
        clientTls.startHandshake()
        bridgeHttps(host, port, clientTls.inputStream, clientTls.outputStream, secure = true)
    }

    private suspend fun handlePlainHttp(client: Socket, input: InputStream) {
        val buffer = input.readNBytesCompat(64 * 1024)
        when (val parsed = httpParser.parseRequest(buffer, buffer.size)) {
            is HttpParseResult.Request -> {
                val req = parsed.request
                val host = req.host ?: return
                val entry = baseEntry(host, 80, "http", req.method, req.target, Protocol.HTTP_1_1)
                    .copy(requestHeaders = req.headers.toMap(), requestBody = req.body, requestSize = req.body.size.toLong())
                val afterRules = pipeline.onRequest(entry)
                forwardAndCapture(host, 80, secure = false, entry = afterRules, client.getOutputStream())
            }
            else -> Unit
        }
    }

    private suspend fun bridgeHttps(
        host: String, port: Int, clientIn: InputStream, clientOut: OutputStream, secure: Boolean,
    ) {
        val buffer = clientIn.readNBytesCompat(64 * 1024)
        if (buffer.isEmpty()) return
        when (val parsed = httpParser.parseRequest(buffer, buffer.size)) {
            is HttpParseResult.Request -> {
                val req = parsed.request
                val entry = baseEntry(host, port, "https", req.method, req.target, Protocol.HTTP_1_1)
                    .copy(requestHeaders = req.headers.toMap(), requestBody = req.body, requestSize = req.body.size.toLong())
                val afterRules = pipeline.onRequest(entry)
                forwardAndCapture(host, port, secure, afterRules, clientOut)
            }
            else -> Unit
        }
    }

    private suspend fun forwardAndCapture(
        host: String, port: Int, secure: Boolean, entry: TrafficEntry, clientOut: OutputStream,
    ) {
        // A mock/short-circuit rule may supply a response without any upstream call.
        pipeline.mockResponse(entry)?.let { mocked ->
            writeResponse(clientOut, mocked)
            sink.onExchange(mocked.copy(state = TrafficState.MOCKED))
            return
        }
        throttler.applyLatency()
        val upstream = proxyChain.connect(host, port)
        val socket = if (secure) tls.upstreamSocket(host, port, upstream) else upstream
        try {
            writeRequest(socket.getOutputStream(), entry)
            val respBytes = socket.getInputStream().readNBytesCompat(1 * 1024 * 1024)
            val completed = parseResponseInto(entry, respBytes)
            val final = pipeline.onResponse(completed)
            writeResponse(clientOut, final)
            sink.onExchange(final.copy(state = TrafficState.COMPLETE, endTimeMs = System.currentTimeMillis()))
        } finally {
            runCatching { socket.close() }
            runCatching { upstream.close() }
        }
    }

    private fun parseResponseInto(entry: TrafficEntry, bytes: ByteArray): TrafficEntry {
        return when (val parsed = httpParser.parseResponse(bytes, bytes.size)) {
            is HttpParseResult.Response -> entry.copy(
                statusCode = parsed.response.statusCode,
                statusMessage = parsed.response.reasonPhrase,
                responseHeaders = parsed.response.headers.toMap(),
                responseBody = parsed.response.body,
                responseSize = parsed.response.body.size.toLong(),
            )
            else -> entry.copy(state = TrafficState.FAILED)
        }
    }

    private fun writeRequest(out: OutputStream, e: TrafficEntry) {
        val sb = StringBuilder("${e.method} ${e.path} HTTP/1.1\r\n")
        val headers = LinkedHashMap(e.requestHeaders)
        headers.putIfAbsent("Host", e.host)
        headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        e.requestBody?.let { out.write(it) }
        out.flush()
    }

    private fun writeResponse(out: OutputStream, e: TrafficEntry) {
        val sb = StringBuilder("HTTP/1.1 ${e.statusCode} ${e.statusMessage}\r\n")
        val headers = LinkedHashMap(e.responseHeaders)
        val body = e.responseBody ?: ByteArray(0)
        headers["Content-Length"] = body.size.toString()
        headers.remove("Transfer-Encoding")
        headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun baseEntry(host: String, port: Int, scheme: String, method: String, target: String, proto: Protocol) =
        TrafficEntry(
            protocol = proto,
            state = TrafficState.REQUESTING,
            method = method,
            scheme = scheme,
            host = host,
            port = port,
            path = target,
            startTimeMs = System.currentTimeMillis(),
            remoteAddress = host,
        )

    private fun readLine(input: InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }
}

/** Reads up to [max] bytes that are currently available, blocking for at least one. */
private fun InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val chunk = ByteArray(16 * 1024)
    var total = 0
    while (total < max) {
        val n = read(chunk)
        if (n < 0) break
        out.write(chunk, 0, n)
        total += n
        if (available() == 0) break
    }
    return out.toByteArray()
}
