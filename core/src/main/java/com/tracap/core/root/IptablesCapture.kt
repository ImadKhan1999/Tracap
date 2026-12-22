package com.tracap.core.root

/**
 * Alternative capture path (rooted devices): redirect outbound HTTP/HTTPS to the local
 * proxy using iptables NAT rules, so a real VPN can run alongside Tracap.
 *
 * Safety contract, enforced here:
 *  - Only ADDs/DELETEs Tracap's own rules in the nat table OUTPUT chain.
 *  - Never flushes (-F) or modifies any rule it did not create.
 *  - Every rule carries a unique Tracap comment tag for safe, exact cleanup.
 *  - Cleanup removes exactly the rules it added, and is also safe to call on crash/stop.
 */
class IptablesCapture(private val shell: RootShell, private val log: OperationLog) {

    companion object {
        private const val TAG = "tracap-redirect"
    }

    private val addedRules = mutableListOf<String>()

    /** Insert REDIRECT rules sending outbound 80/443 to [proxyPort] (skipping the proxy's own uid). */
    suspend fun start(proxyPort: Int, appUid: Int): Boolean {
        val rules = listOf(
            // Do not redirect Tracap's own traffic (prevents a redirect loop).
            "iptables -t nat -A OUTPUT -p tcp -m owner --uid-owner $appUid -m comment --comment $TAG -j RETURN",
            "iptables -t nat -A OUTPUT -p tcp --dport 80 -m comment --comment $TAG -j REDIRECT --to-ports $proxyPort",
            "iptables -t nat -A OUTPUT -p tcp --dport 443 -m comment --comment $TAG -j REDIRECT --to-ports $proxyPort",
        )
        for (rule in rules) {
            val result = shell.run(rule)
            val undo = rule.replaceFirst("-A OUTPUT", "-D OUTPUT")
            log.record("Add iptables redirect", rule, undo, result.success)
            if (result.success) addedRules.add(rule) else { stop(); return false }
        }
        return true
    }

    /** Remove exactly the rules Tracap added. Safe to call multiple times. */
    suspend fun stop(): Boolean {
        var allOk = true
        // Delete in reverse insertion order; each delete mirrors a specific add.
        for (rule in addedRules.reversed()) {
            val delete = rule.replaceFirst("-A OUTPUT", "-D OUTPUT")
            val result = shell.run(delete)
            log.record("Remove iptables redirect", delete, null, result.success)
            if (!result.success) allOk = false
        }
        addedRules.clear()
        return allOk
    }

    /** Verify no stale Tracap rules remain (read-only). */
    suspend fun listTracapRules(): String {
        val result = shell.run("iptables -t nat -L OUTPUT -n -v")
        return if (result.allowed) result.output.lines().filter { it.contains(TAG) }.joinToString("\n") else ""
    }
}
