package com.tracap.core.rules

import com.tracap.data.model.RuleMatcher
import com.tracap.data.model.TrafficEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Mirror routing: duplicate matching traffic to a secondary destination (for logging,
 * shadow testing, or analytics) without affecting the primary request/response.
 */
class MirrorRules(private val sender: RequestSender = RequestSender()) {

    data class Mirror(
        val id: Long,
        val matcher: RuleMatcher,
        val mirrorScheme: String,
        val mirrorHost: String,
        val mirrorPort: Int,
        val enabled: Boolean = true,
    )

    private val mirrors = CopyOnWriteArrayList<Mirror>()
    fun setMirrors(list: List<Mirror>) { mirrors.clear(); mirrors.addAll(list) }
    fun add(m: Mirror) = mirrors.add(m)
    fun all(): List<Mirror> = mirrors.toList()

    /** Asynchronously fire a copy of [entry] to each matching mirror. Fire-and-forget. */
    fun mirror(entry: TrafficEntry, scope: CoroutineScope) {
        mirrors.filter { it.enabled && RuleMatching.matches(it.matcher, entry) }.forEach { m ->
            val copy = entry.copy(scheme = m.mirrorScheme, host = m.mirrorHost, port = m.mirrorPort)
            scope.launch(Dispatchers.IO) { runCatching { sender.send(copy) } }
        }
    }
}
