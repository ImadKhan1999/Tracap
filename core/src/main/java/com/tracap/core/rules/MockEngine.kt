package com.tracap.core.rules

import com.tracap.data.model.MockRule
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import java.util.concurrent.CopyOnWriteArrayList

/** Matches requests against canned responses, with simple {{template}} variable support. */
class MockEngine {

    private val rules = CopyOnWriteArrayList<MockRule>()

    fun setRules(newRules: List<MockRule>) { rules.clear(); rules.addAll(newRules) }
    fun add(rule: MockRule) { rules.add(rule) }
    fun all(): List<MockRule> = rules.toList()

    /** Returns a mocked response entry if a rule matches, else null. */
    fun match(entry: TrafficEntry): TrafficEntry? {
        val rule = rules.firstOrNull { it.enabled && RuleMatching.matches(it.matcher, entry) } ?: return null
        val body = expand(rule.body, entry)
        return entry.copy(
            statusCode = rule.statusCode,
            statusMessage = reason(rule.statusCode),
            responseHeaders = rule.headers,
            responseBody = body.toByteArray(Charsets.UTF_8),
            responseSize = body.toByteArray().size.toLong(),
            state = TrafficState.MOCKED,
            endTimeMs = System.currentTimeMillis() + rule.delayMs,
        )
    }

    private fun expand(template: String, entry: TrafficEntry): String = template
        .replace("{{host}}", entry.host)
        .replace("{{path}}", entry.path)
        .replace("{{method}}", entry.method)
        .replace("{{timestamp}}", System.currentTimeMillis().toString())

    private fun reason(code: Int): String = when (code) {
        200 -> "OK"; 201 -> "Created"; 204 -> "No Content"; 301 -> "Moved Permanently"
        302 -> "Found"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"
        404 -> "Not Found"; 500 -> "Internal Server Error"; 502 -> "Bad Gateway"
        503 -> "Service Unavailable"; else -> ""
    }
}
