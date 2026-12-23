package com.tracap.core.proxy

import java.util.concurrent.ConcurrentHashMap

/**
 * Decides which TLS connections to decrypt. Apps that do not trust the Tracap CA, or that pin
 * certificates, are detected by their failed connections and passed through untouched from then
 * on, so capturing never breaks an app for longer than its first attempts.
 */
class InterceptPolicy(private val decryptEnabled: () -> Boolean) {

    private val passthrough = ConcurrentHashMap.newKeySet<String>()
    private val unused = ConcurrentHashMap<String, Int>()

    fun shouldDecrypt(app: String?, host: String): Boolean =
        decryptEnabled() && key(app, host) !in passthrough

    /** The client refused our certificate outright. */
    fun onRejected(app: String?, host: String) { passthrough.add(key(app, host)) }

    /**
     * The client went away without sending a request. Pinned apps do this right after the
     * handshake, but so do browsers with speculative connections, so allow a few.
     */
    fun onUnused(app: String?, host: String) {
        val k = key(app, host)
        val count = (unused[k] ?: 0) + 1
        unused[k] = count
        if (count >= MAX_UNUSED) passthrough.add(k)
    }

    fun onDecrypted(app: String?, host: String) { unused[key(app, host)] = -100 }

    private fun key(app: String?, host: String) = "${app.orEmpty()}|$host"

    private companion object { const val MAX_UNUSED = 3 }
}
