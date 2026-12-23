package com.tracap.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.FileInputStream
import java.net.URL
import java.security.KeyStore
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Debug-only test hooks the CI emulator test drives with `am broadcast`. This class lives in the
 * debug source set only, so it is never part of a release build.
 *
 * HTTPS_CHECK opens an HttpsURLConnection to the given URL using the platform default trust
 * (the system CA store), and logs the outcome. TRUST_DUMP logs how many anchors the default
 * system X509TrustManager reports and whether the Tracap CA is among them. Together they let the
 * CI test prove that installing the Tracap CA into the system store makes an ordinary app — one
 * trusting only the system store, not user-installed certificates — accept a Tracap-signed cert.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    ACTION_HTTPS_CHECK -> httpsCheck(intent.getStringExtra("url"))
                    ACTION_TRUST_DUMP -> trustDump()
                    ACTION_TRUST_VERIFY -> trustVerify(
                        intent.getStringExtra("leaf"), intent.getStringExtra("ca"),
                    )
                }
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun httpsCheck(url: String?) {
        if (url == null) return
        try {
            // Trust exactly the current system CA store, as a freshly launched app would build it.
            // (SSLContext.getDefault() is a process-wide singleton and can cache an older store,
            // so we build the trust fresh rather than reuse it.)
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            val context = SSLContext.getInstance("TLS")
            context.init(null, factory.trustManagers, null)
            val connection = URL(url).openConnection() as HttpsURLConnection
            connection.sslSocketFactory = context.socketFactory
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            Log.i(TAG, "$MARKER provider=${context.provider?.name} result=${connection.responseCode}")
            connection.disconnect()
        } catch (e: Exception) {
            Log.i(TAG, "$MARKER error=${e.javaClass.simpleName}:${e.message}")
        }
        // Does the same URL succeed if we also route through the stock platform provider explicitly?
        try {
            val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            f.init(null as KeyStore?)
            val ctx = SSLContext.getInstance("TLS", "AndroidOpenSSL")
            ctx.init(null, f.trustManagers, null)
            val c = URL(url).openConnection() as HttpsURLConnection
            c.sslSocketFactory = ctx.socketFactory
            c.connectTimeout = 8_000
            c.readTimeout = 8_000
            Log.i(TAG, "TRACAP_SYSTRUST2 provider=${ctx.provider?.name} result=${c.responseCode}")
            c.disconnect()
        } catch (e: Exception) {
            Log.i(TAG, "TRACAP_SYSTRUST2 error=${e.javaClass.simpleName}:${e.message}")
        }
    }

    // Pure cert-path check, no sockets: does the system trust store anchor a Tracap-signed leaf?
    // Separates "the store anchors the chain" from "the HTTPS probe connects", so a failure points
    // at the store lookup rather than the server/hostname/socket path.
    private fun trustVerify(leafPath: String?, caPath: String?) {
        try {
            val cf = java.security.cert.CertificateFactory.getInstance("X509")
            val leaf = FileInputStream(leafPath).use {
                cf.generateCertificate(it) as java.security.cert.X509Certificate
            }
            val ca = FileInputStream(caPath).use {
                cf.generateCertificate(it) as java.security.cert.X509Certificate
            }
            val chain = arrayOf(leaf, ca)
            // 1) platform default store (init(null)) — what a real app uses.
            val defFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            defFactory.init(null as KeyStore?)
            val defTm = defFactory.trustManagers.filterIsInstance<X509TrustManager>().first()
            val def = runCatching { defTm.checkServerTrusted(chain, "RSA") }
                .fold({ "OK" }, { "FAIL:${it.javaClass.simpleName}:${it.message}" })
            // Leaf alone: forces the store to supply the issuer (findIssuer), as a handshake that
            // sends only the leaf would. Isolates a findIssuer failure from an anchoring one.
            val leafOnly = runCatching { defTm.checkServerTrusted(arrayOf(leaf), "RSA") }
                .fold({ "OK" }, { "FAIL:${it.javaClass.simpleName}:${it.message}" })
            // 2) a store built only from the CA file — proves the chain itself anchors.
            val ks = KeyStore.getInstance(KeyStore.getDefaultType())
            ks.load(null, null)
            ks.setCertificateEntry("ca", ca)
            val ksFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            ksFactory.init(ks)
            val ksTm = ksFactory.trustManagers.filterIsInstance<X509TrustManager>().first()
            val direct = runCatching { ksTm.checkServerTrusted(chain, "RSA") }
                .fold({ "OK" }, { "FAIL:${it.javaClass.simpleName}:${it.message}" })
            Log.i(TAG, "TRACAP_VERIFY default=$def leaf-only=$leafOnly ca-only=$direct")
        } catch (e: Exception) {
            Log.i(TAG, "TRACAP_VERIFY error=${e.javaClass.simpleName}:${e.message}")
        }
    }

    private fun trustDump() {
        try {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            val trustManager = factory.trustManagers.filterIsInstance<X509TrustManager>().first()
            val issuers = trustManager.acceptedIssuers
            val tracap = issuers.any { it.subjectX500Principal.name.contains("Tracap") }
            Log.i(TAG, "TRACAP_TRUSTDUMP count=${issuers.size} tracap=$tracap")
        } catch (e: Exception) {
            Log.i(TAG, "TRACAP_TRUSTDUMP error=${e.javaClass.simpleName}:${e.message}")
        }
    }

    companion object {
        private const val TAG = "TracapDebug"
        private const val MARKER = "TRACAP_SYSTRUST"
        private const val ACTION_HTTPS_CHECK = "com.tracap.app.debug.HTTPS_CHECK"
        private const val ACTION_TRUST_DUMP = "com.tracap.app.debug.TRUST_DUMP"
        private const val ACTION_TRUST_VERIFY = "com.tracap.app.debug.TRUST_VERIFY"
    }
}
