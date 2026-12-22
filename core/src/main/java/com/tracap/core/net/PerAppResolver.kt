package com.tracap.core.net

import java.io.File

/**
 * Resolves the owning app UID for a captured connection by reading the kernel's
 * /proc/net tables (tcp, tcp6, udp, udp6). Used for per-app capture filtering.
 * Read-only; no privileged access required for the app's own namespace.
 */
class PerAppResolver {

    /**
     * Find the UID that owns the local endpoint [localPort] for [protocol]
     * ("tcp", "tcp6", "udp", "udp6"). Returns -1 if not found.
     */
    fun uidForLocalPort(localPort: Int, protocol: String = "tcp"): Int {
        val file = File("/proc/net/$protocol")
        if (!file.canRead()) return -1
        val hexPort = "%04X".format(localPort)
        return runCatching {
            file.useLines { lines ->
                lines.drop(1).firstNotNullOfOrNull { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    if (cols.size < 8) return@firstNotNullOfOrNull null
                    val local = cols[1].substringAfterLast(':')
                    if (local.equals(hexPort, ignoreCase = true)) cols[7].toIntOrNull() else null
                }
            } ?: -1
        }.getOrDefault(-1)
    }
}
