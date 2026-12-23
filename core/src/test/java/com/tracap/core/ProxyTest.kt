package com.tracap.core

import com.tracap.core.cert.CertificateManager
import com.tracap.core.net.Flow
import com.tracap.core.net.FlowTable
import com.tracap.core.proxy.CaptureSink
import com.tracap.core.proxy.HttpProxyHandler
import com.tracap.core.proxy.InterceptPolicy
import com.tracap.core.proxy.ProxyChain
import com.tracap.core.proxy.ProxyServer
import com.tracap.core.rules.AccessControl
import com.tracap.core.rules.BreakpointEngine
import com.tracap.core.rules.CookieManager
import com.tracap.core.rules.MapLocal
import com.tracap.core.rules.MapRemote
import com.tracap.core.rules.MockEngine
import com.tracap.core.rules.RewriteEngine
import com.tracap.core.rules.RulePipeline
import com.tracap.core.rules.ScriptEngine
import com.tracap.core.rules.TriggerEngine
import com.tracap.core.throttle.NetworkThrottler
import com.tracap.core.tls.TlsInterceptor
import com.tracap.data.model.RewriteAction
import com.tracap.data.model.RewriteRule
import com.tracap.data.model.RewriteTarget
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import kotlin.concurrent.thread

/** Drives the proxy with real sockets, standing in for the VPN by filling the flow table. */
@RunWith(Parameterized::class)
class ProxyTest(private val bundledTls: Boolean) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name = "bundledTls={0}")
        fun libraries() = listOf(false, true)
    }

    @get:Rule val folder = TemporaryFolder()

    private val captured = LinkedBlockingQueue<TrafficEntry>()
    private val flows = FlowTable()
    private val rewrite = RewriteEngine()
    private lateinit var appCa: CertificateManager
    private lateinit var serverCa: CertificateManager
    private lateinit var policy: InterceptPolicy
    private lateinit var proxy: ProxyServer
    private var proxyPort = 0
    private val servers = ArrayList<ServerSocket>()

    @Before fun setUp() {
        appCa = CertificateManager(folder.newFolder())
        serverCa = CertificateManager(folder.newFolder())
        policy = InterceptPolicy { true }
        val pipeline = RulePipeline(
            AccessControl(), rewrite, ScriptEngine(), BreakpointEngine(), MockEngine(), MapLocal(), MapRemote(),
            TriggerEngine(), CookieManager(),
        )
        val tls = TlsInterceptor(
            appCa, trusting(serverCa).socketFactory, if (bundledTls) TlsInterceptor.bundledProvider() else null,
        )
        proxy = ProxyServer({ executor ->
            HttpProxyHandler(
                flows, tls, ProxyChain(), NetworkThrottler(), pipeline, CaptureSink { captured.add(it) }, policy, executor,
            )
        })
        proxyPort = proxy.start()
    }

    @After fun tearDown() {
        proxy.stop()
        servers.forEach { it.close() }
    }

    private fun trusting(ca: CertificateManager): SSLContext {
        val store = KeyStore.getInstance("PKCS12").apply { load(null, null); setCertificateEntry("ca", ca.caCertificate) }
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        return SSLContext.getInstance("TLS").apply { init(null, tmf.trustManagers, null) }
    }

    /** A server that answers each request with the next of [responses] on every connection. */
    private fun server(secureAs: String? = null, vararg responses: ByteArray, requests: MutableList<String> = ArrayList()): Int {
        val listener = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { servers += it }
        val tls = TlsInterceptor(serverCa)
        thread(isDaemon = true) {
            while (true) {
                val raw = runCatching { listener.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        val s = if (secureAs != null) tls.serverSocketFor(secureAs, raw) else raw
                        val input = BufferedInputStream(s.getInputStream())
                        for (r in responses) {
                            requests += readMessage(input) ?: break
                            s.getOutputStream().write(r)
                            s.getOutputStream().flush()
                        }
                        s.close()
                    }
                }
            }
        }
        return listener.localPort
    }

    private fun readMessage(input: InputStream): String? {
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0) return null
            head.append(b.toChar())
        }
        val size = Regex("content-length: (\\d+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.toInt() ?: 0
        repeat(size) { head.append(input.read().toChar()) }
        return head.toString()
    }

    /** Opens a client connection that the proxy sees as redirected from 127.0.0.1:[port]. */
    private fun connect(port: Int, forwardPrefix: ByteArray? = null): Pair<Socket, Flow> {
        val flow = Flow("10.0.0.1", 1234, "127.0.0.1", port)
        val socket = Socket().apply { bind(InetSocketAddress("127.0.0.1", 0)); soTimeout = 10_000 }
        flows.register(socket.localPort, flow)
        forwardPrefix?.let { flow.onClientBytes(it, 0, it.size) }
        socket.connect(InetSocketAddress("127.0.0.1", proxyPort))
        return socket to flow
    }

    /** Mirrors what the VPN engine does: everything the client writes is also shown to the flow. */
    private fun tlsRelay(port: Int): Int {
        val front = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).also { servers += it }
        thread(isDaemon = true) {
            runCatching {
                val app = front.accept()
                val (toProxy, flow) = connect(port)
                thread(isDaemon = true) {
                    runCatching { toProxy.getInputStream().copyTo(app.getOutputStream()) }
                    app.close()
                }
                val chunk = ByteArray(8192)
                try {
                    while (true) {
                        val n = app.getInputStream().read(chunk)
                        if (n < 0) break
                        flow.onClientBytes(chunk, 0, n)
                        toProxy.getOutputStream().write(chunk, 0, n)
                    }
                } finally {
                    flow.onClientEnd()
                    toProxy.close()
                }
            }
        }
        return front.localPort
    }

    private fun tlsConnect(port: Int, host: String, trust: CertificateManager): SSLSocket {
        val socket = trusting(trust).socketFactory.createSocket("127.0.0.1", tlsRelay(port)) as SSLSocket
        socket.soTimeout = 10_000
        socket.sslParameters = socket.sslParameters.apply { serverNames = listOf(SNIHostName(host)) }
        return socket
    }

    private fun ok(body: String, vararg headers: String) =
        ("HTTP/1.1 200 OK\r\n" + headers.joinToString("") { "$it\r\n" } +
            "Content-Length: ${body.length}\r\n\r\n$body").toByteArray()

    private fun next(): TrafficEntry = captured.poll(10, TimeUnit.SECONDS).also { assertNotNull("nothing captured", it) }!!

    @Test fun `plain http is forwarded and recorded over one connection`() {
        val port = server(null, ok("one", "Set-Cookie: a=1", "Set-Cookie: b=2"), ok("two"))
        val request = "GET /x HTTP/1.1\r\nHost: example.test\r\n\r\n".toByteArray()
        val (client, _) = connect(port, request)
        client.getOutputStream().write(request)
        val first = readMessage(client.getInputStream())!!
        assertTrue(first, first.endsWith("one") && first.contains("Set-Cookie: a=1\r\nSet-Cookie: b=2"))
        client.getOutputStream().write(request)
        assertTrue(readMessage(client.getInputStream())!!.endsWith("two"))
        val entry = next()
        assertEquals("http://example.test:$port/x", entry.url)
        assertEquals("a=1\nb=2", entry.responseHeaders["Set-Cookie"])
        assertEquals("one", String(entry.responseBody!!))
        assertEquals("two", String(next().responseBody!!))
    }

    @Test fun `chunked gzip body is relayed intact and stored decoded`() {
        val text = "hello ".repeat(5000)
        val zipped = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.toByteArray()) } }.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\nTransfer-Encoding: chunked\r\n\r\n".toByteArray())
        zipped.toList().chunked(50).forEach { c ->
            out.write("${c.size.toString(16)}\r\n".toByteArray()); out.write(c.toByteArray()); out.write("\r\n".toByteArray())
        }
        out.write("0\r\n\r\n".toByteArray())
        val port = server(null, out.toByteArray())
        val request = "GET / HTTP/1.1\r\nHost: e.test\r\nConnection: close\r\n\r\n".toByteArray()
        val (client, _) = connect(port, request)
        client.getOutputStream().write(request)
        assertTrue(client.getInputStream().readBytes().size > zipped.size)
        assertEquals(text, String(next().responseBody!!))
    }

    @Test fun `https is decrypted with a certificate chain the client accepts`() {
        val requests = ArrayList<String>()
        val port = server("secure.test", ok("secret"), requests = requests)
        val client = tlsConnect(port, "secure.test", appCa)
        client.outputStream.write("POST /login HTTP/1.1\r\nHost: secure.test\r\nContent-Length: 4\r\n\r\nuser".toByteArray())
        assertTrue(readMessage(client.inputStream)!!.endsWith("secret"))
        val entry = next()
        assertEquals("https://secure.test:$port/login", entry.url)
        assertEquals("user", String(entry.requestBody!!))
        assertTrue(requests.single().endsWith("user"))
    }

    @Test fun `a client that rejects our certificate gets the real one next time`() {
        val port = server("pinned.test", ok("direct"))
        try {
            tlsConnect(port, "pinned.test", serverCa).startHandshake()
            fail("the first connection should be refused by the client")
        } catch (_: SSLException) {
        }
        assertEquals(TrafficState.FAILED, next().state)
        val client = tlsConnect(port, "pinned.test", serverCa)
        client.outputStream.write("GET / HTTP/1.1\r\nHost: pinned.test\r\n\r\n".toByteArray())
        assertTrue(readMessage(client.inputStream)!!.endsWith("direct"))
        client.close()
        val entry = next()
        assertEquals("CONNECT", entry.method)
        assertEquals("pinned.test", entry.host)
    }

    @Test fun `a client that hangs up right after the handshake is passed through next time`() {
        val port = server("okhttp.test", ok("direct"))
        tlsConnect(port, "okhttp.test", appCa).apply { startHandshake(); close() }
        assertEquals(TrafficState.FAILED, next().state)
        val client = tlsConnect(port, "okhttp.test", serverCa)
        client.outputStream.write("GET / HTTP/1.1\r\nHost: okhttp.test\r\n\r\n".toByteArray())
        assertTrue(readMessage(client.inputStream)!!.endsWith("direct"))
    }

    @Test fun `a client that drops the connection after the handshake is passed through next time`() {
        val port = server("abrupt.test", ok("direct"))
        val raw = tlsRelay(port)
        val plain = Socket("127.0.0.1", raw)
        val first = trusting(appCa).socketFactory.createSocket(plain, "abrupt.test", port, true) as SSLSocket
        first.startHandshake()
        plain.close()
        assertEquals(TrafficState.FAILED, next().state)
        val client = tlsConnect(port, "abrupt.test", serverCa)
        client.outputStream.write("GET / HTTP/1.1\r\nHost: abrupt.test\r\n\r\n".toByteArray())
        assertTrue(readMessage(client.inputStream)!!.endsWith("direct"))
    }

    @Test fun `an upstream certificate for another host is refused`() {
        val port = server("other.test", ok("evil"))
        val client = tlsConnect(port, "bank.test", appCa)
        client.outputStream.write("GET / HTTP/1.1\r\nHost: bank.test\r\n\r\n".toByteArray())
        assertTrue(readMessage(client.inputStream)!!.startsWith("HTTP/1.1 502"))
        assertEquals(TrafficState.FAILED, next().state)
    }

    @Test fun `response rewrite rules change what the client receives`() {
        rewrite.add(
            RewriteRule(name = "r", target = RewriteTarget.RESPONSE_BODY, action = RewriteAction.REPLACE, matchValue = "cat", replacement = "horse"),
        )
        val port = server(null, ok("a cat"))
        val request = "GET / HTTP/1.1\r\nHost: e.test\r\n\r\n".toByteArray()
        val (client, _) = connect(port, request)
        client.getOutputStream().write(request)
        assertTrue(readMessage(client.getInputStream())!!.endsWith("a horse"))
    }

    @Test fun `unknown protocols where the server speaks first are relayed`() {
        val listener = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).also { servers += it }
        thread(isDaemon = true) {
            val s = listener.accept()
            s.getOutputStream().write("220 ready\r\n".toByteArray())
            s.getInputStream().copyTo(s.getOutputStream())
            s.shutdownOutput()
        }
        val (client, _) = connect(listener.localPort)
        val greeting = ByteArray(11).also { java.io.DataInputStream(client.getInputStream()).readFully(it) }
        assertArrayEquals("220 ready\r\n".toByteArray(), greeting)
        client.getOutputStream().write("QUIT".toByteArray())
        client.shutdownOutput()
        assertEquals("QUIT", String(client.getInputStream().readBytes()))
        assertEquals(4, next().requestSize)
    }
}
