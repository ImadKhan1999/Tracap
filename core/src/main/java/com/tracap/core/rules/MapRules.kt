package com.tracap.core.rules

import com.tracap.data.model.RuleMatcher
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Map Local: serve a matching request from a local file instead of the network. */
class MapLocal {

    data class Mapping(
        val id: Long,
        val matcher: RuleMatcher,
        val filePath: String,
        val contentType: String = "application/json",
        val statusCode: Int = 200,
        val enabled: Boolean = true,
    )

    private val mappings = CopyOnWriteArrayList<Mapping>()
    fun setMappings(list: List<Mapping>) { mappings.clear(); mappings.addAll(list) }
    fun add(m: Mapping) = mappings.add(m)
    fun all(): List<Mapping> = mappings.toList()

    fun resolve(entry: TrafficEntry): TrafficEntry? {
        val m = mappings.firstOrNull { it.enabled && RuleMatching.matches(it.matcher, entry) } ?: return null
        val file = File(m.filePath)
        if (!file.canRead()) return null
        val body = file.readBytes()
        return entry.copy(
            statusCode = m.statusCode,
            statusMessage = "OK",
            responseHeaders = mapOf("Content-Type" to m.contentType),
            responseBody = body,
            responseSize = body.size.toLong(),
            state = TrafficState.MOCKED,
        )
    }
}

/** Map Remote: transparently redirect matching requests to a different host/URL. */
class MapRemote {

    data class Mapping(
        val id: Long,
        val matcher: RuleMatcher,
        val targetScheme: String,
        val targetHost: String,
        val targetPort: Int,
        val pathReplacement: String? = null,
        val enabled: Boolean = true,
    )

    private val mappings = CopyOnWriteArrayList<Mapping>()
    fun setMappings(list: List<Mapping>) { mappings.clear(); mappings.addAll(list) }
    fun add(m: Mapping) = mappings.add(m)
    fun all(): List<Mapping> = mappings.toList()

    fun rewrite(entry: TrafficEntry): TrafficEntry {
        val m = mappings.firstOrNull { it.enabled && RuleMatching.matches(it.matcher, entry) } ?: return entry
        return entry.copy(
            scheme = m.targetScheme,
            host = m.targetHost,
            port = m.targetPort,
            path = m.pathReplacement ?: entry.path,
            requestHeaders = entry.requestHeaders.toMutableMap().apply { this["Host"] = m.targetHost },
        )
    }
}
