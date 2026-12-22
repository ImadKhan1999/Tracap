package com.tracap.core.rules

import com.tracap.data.model.TrafficEntry
import java.util.concurrent.CopyOnWriteArrayList

/** Host allow/block lists. Block list wins; an allow list, when non-empty, is exclusive. */
class AccessControl {

    private val blocked = CopyOnWriteArrayList<String>()
    private val allowed = CopyOnWriteArrayList<String>()

    fun block(hostPattern: String) { blocked.addIfAbsent(hostPattern) }
    fun unblock(hostPattern: String) { blocked.remove(hostPattern) }
    fun allow(hostPattern: String) { allowed.addIfAbsent(hostPattern) }
    fun clearAllow() = allowed.clear()

    fun blockedHosts(): List<String> = blocked.toList()
    fun allowedHosts(): List<String> = allowed.toList()

    /** True if traffic to [entry]'s host should be permitted. */
    fun isAllowed(entry: TrafficEntry): Boolean {
        if (blocked.any { hostMatches(it, entry.host) }) return false
        if (allowed.isNotEmpty() && allowed.none { hostMatches(it, entry.host) }) return false
        return true
    }

    private fun hostMatches(pattern: String, host: String): Boolean =
        pattern == host || (pattern.startsWith("*.") && host.endsWith(pattern.substring(1)))
}
