package com.tracap.core.tls

import com.tracap.core.cert.CertificateManager
import com.tracap.data.model.TlsInfo
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
import org.bouncycastle.tls.crypto.impl.jcajce.JcaTlsCryptoProvider
import java.net.Socket
import java.security.KeyStore
import java.security.Provider
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Performs TLS MITM for authorized interception: presents a dynamically generated
 * leaf certificate (signed by the Tracap root CA) to the client, and opens a real
 * TLS connection upstream. Supports TLS 1.2 and TLS 1.3.
 */
class TlsInterceptor(
    private val certManager: CertificateManager,
    private val upstreamFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
    private val serverProvider: Provider? = null,
) {
    private val serverContexts = ConcurrentHashMap<String, SSLContext>()


    companion object {
        /**
         * TLS implemented by the bundled BouncyCastle instead of the operating system. Android 7's
         * own library fails every handshake when it acts as a server.
         */
        fun bundledProvider(): Provider = BouncyCastleJsseProvider(
            false, JcaTlsCryptoProvider().setProvider(BouncyCastleProvider()),
        )

        private val PROTOCOLS = arrayOf("TLSv1.3", "TLSv1.2")
    }

    /** Wrap an accepted client socket in a server-side TLS socket impersonating [host]. */
    fun serverSocketFor(host: String, plain: Socket): SSLSocket {
        val ctx = serverContexts.getOrPut(host) { createServerContext(host) }
        val socket = ctx.socketFactory.createSocket(plain, host, plain.port, true) as SSLSocket
        socket.useClientMode = false
        socket.enabledProtocols = PROTOCOLS.filter { it in socket.supportedProtocols }.toTypedArray()
        return socket
    }

    private fun createServerContext(host: String): SSLContext {
        val leaf = certManager.leafFor(host)
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(
                "leaf", leaf.keyPair.private, CharArray(0),
                arrayOf<X509Certificate>(leaf.certificate, certManager.caCertificate),
            )
        }
        val kmf = if (serverProvider != null) KeyManagerFactory.getInstance("PKIX", serverProvider)
        else KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, CharArray(0))
        val ctx = if (serverProvider != null) SSLContext.getInstance("TLS", serverProvider)
        else SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, null, null)
        return ctx
    }

    /** Open a real upstream TLS connection to [host]:[port], optionally over [tunnel]. */
    fun upstreamSocket(host: String, port: Int, tunnel: Socket? = null): SSLSocket {
        val factory = upstreamFactory
        val socket = if (tunnel != null) {
            factory.createSocket(tunnel, host, port, true) as SSLSocket
        } else {
            factory.createSocket(host, port) as SSLSocket
        }
        socket.enabledProtocols = PROTOCOLS.filter { it in socket.supportedProtocols }.toTypedArray()
        val params = socket.sslParameters
        if (!isIpAddress(host)) params.serverNames = listOf(SNIHostName(host))
        // The app only sees our certificate, so the real server's identity must be checked here.
        params.endpointIdentificationAlgorithm = "HTTPS"
        socket.sslParameters = params
        socket.startHandshake()
        return socket
    }

    /** Extract TLS session metadata after an upstream handshake. */
    fun describe(socket: SSLSocket, sni: String?): TlsInfo {
        val session = socket.session
        val chain = runCatching {
            session.peerCertificates.filterIsInstance<X509Certificate>().map { cert ->
                TlsInfo.CertSummary(
                    subject = cert.subjectX500Principal.name,
                    issuer = cert.issuerX500Principal.name,
                    notBefore = cert.notBefore.time,
                    notAfter = cert.notAfter.time,
                    sha256Fingerprint = fingerprint(cert),
                )
            }
        }.getOrDefault(emptyList())
        return TlsInfo(
            negotiatedVersion = session.protocol,
            cipherSuite = session.cipherSuite,
            sni = sni,
            alpn = runCatching { socket.applicationProtocol }.getOrNull(),
            certificateChain = chain,
        )
    }

    private fun fingerprint(cert: X509Certificate): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(cert.encoded).joinToString(":") { "%02X".format(it) }
    }

    private fun isIpAddress(host: String) = host.contains(':') || host.all { it.isDigit() || it == '.' }
}
