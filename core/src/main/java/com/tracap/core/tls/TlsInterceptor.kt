package com.tracap.core.tls

import com.tracap.core.cert.CertificateManager
import com.tracap.data.model.TlsInfo
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Performs TLS MITM for authorized interception: presents a dynamically generated
 * leaf certificate (signed by the Tracap root CA) to the client, and opens a real
 * TLS connection upstream. Supports TLS 1.2 and TLS 1.3.
 */
class TlsInterceptor(private val certManager: CertificateManager) {

    companion object {
        private val PROTOCOLS = arrayOf("TLSv1.3", "TLSv1.2")
    }

    /** Wrap an accepted client socket in a server-side TLS socket impersonating [host]. */
    fun serverSocketFor(host: String, plain: Socket): SSLSocket {
        val leaf = certManager.leafFor(host)
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(
                "leaf", leaf.keyPair.private, CharArray(0),
                arrayOf<X509Certificate>(leaf.certificate, certManager.caCertificate),
            )
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, CharArray(0))
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, null, null)
        val socket = ctx.socketFactory.createSocket(plain, host, plain.port, true) as SSLSocket
        socket.useClientMode = false
        socket.enabledProtocols = PROTOCOLS.filter { it in socket.supportedProtocols }.toTypedArray()
        return socket
    }

    /** Open a real upstream TLS connection to [host]:[port], optionally over [tunnel]. */
    fun upstreamSocket(host: String, port: Int, tunnel: Socket? = null): SSLSocket {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val socket = if (tunnel != null) {
            factory.createSocket(tunnel, host, port, true) as SSLSocket
        } else {
            factory.createSocket(host, port) as SSLSocket
        }
        socket.enabledProtocols = PROTOCOLS.filter { it in socket.supportedProtocols }.toTypedArray()
        val params = socket.sslParameters
        params.serverNames = listOf(SNIHostName(host))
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

    /** Trust-all manager used ONLY for the upstream leg when the user opts to ignore upstream cert errors. */
    fun insecureTrustManagers(): Array<TrustManager> = arrayOf(object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    })
}
