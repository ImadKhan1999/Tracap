package com.tracap.core.proxy

import java.util.concurrent.ConcurrentHashMap

/**
 * Decides which TLS connections to decrypt. Apps that do not trust the Tracap CA, or that pin
 * certificates, are detected by their failed connections and passed through untouched from then
 * on, so capturing never breaks an app for longer than its first attempts.
 */
class InterceptPolicy(private val decryptEnabled: () -> Boolean) {

    private val passthrough = ConcurrentHashMap.newKeySet<String>()
    private val decrypted = ConcurrentHashMap.newKeySet<String>()

    fun shouldDecrypt(app: String?, host: String): Boolean =
        decryptEnabled() && key(app, host) !in passthrough

    /** The client refused our certificate outright. */
    fun onRejected(app: String?, host: String) { passthrough.add(key(app, host)) }

    /**
     * The client closed the connection after [heldMs] without sending a request. Apps that check
     * certificates themselves do this right after the handshake, while speculative connections
     * are kept open for a while. Returns true if this counts as a rejection.
     */
    fun onUnused(app: String?, host: String, heldMs: Long): Boolean {
        val k = key(app, host)
        if (heldMs > QUICK_CLOSE_MS || k in decrypted) return false
        passthrough.add(k)
        return true
    }

    fun onDecrypted(app: String?, host: String) { decrypted.add(key(app, host)) }

    private fun key(app: String?, host: String) = "${app.orEmpty()}|$host"

    private companion object { const val QUICK_CLOSE_MS = 1_000L }
}
