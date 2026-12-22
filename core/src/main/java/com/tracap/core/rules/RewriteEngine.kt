package com.tracap.core.rules

import com.tracap.data.model.RewriteAction
import com.tracap.data.model.RewriteRule
import com.tracap.data.model.RewriteTarget
import com.tracap.data.model.TrafficEntry
import java.util.concurrent.CopyOnWriteArrayList

/** Applies pattern-based request/response rewrite rules (headers, body, URL, status). */
class RewriteEngine {

    private val rules = CopyOnWriteArrayList<RewriteRule>()

    fun setRules(newRules: List<RewriteRule>) { rules.clear(); rules.addAll(newRules) }
    fun add(rule: RewriteRule) { rules.add(rule) }
    fun all(): List<RewriteRule> = rules.toList()

    fun applyRequest(entry: TrafficEntry): TrafficEntry =
        rules.filter { it.enabled && RuleMatching.matches(it.matcher, entry) }
            .fold(entry) { acc, rule -> applyRule(acc, rule, response = false) }

    fun applyResponse(entry: TrafficEntry): TrafficEntry =
        rules.filter { it.enabled && RuleMatching.matches(it.matcher, entry) }
            .fold(entry) { acc, rule -> applyRule(acc, rule, response = true) }

    private fun applyRule(entry: TrafficEntry, rule: RewriteRule, response: Boolean): TrafficEntry = when (rule.target) {
        RewriteTarget.REQUEST_HEADER -> if (response) entry else entry.copy(requestHeaders = rewriteHeaders(entry.requestHeaders, rule))
        RewriteTarget.RESPONSE_HEADER -> if (!response) entry else entry.copy(responseHeaders = rewriteHeaders(entry.responseHeaders, rule))
        RewriteTarget.REQUEST_BODY -> if (response) entry else entry.copy(requestBody = rewriteBody(entry.requestBody, rule))
        RewriteTarget.RESPONSE_BODY -> if (!response) entry else entry.copy(responseBody = rewriteBody(entry.responseBody, rule))
        RewriteTarget.URL -> if (response) entry else entry.copy(path = rewriteText(entry.path, rule))
        RewriteTarget.STATUS_CODE -> if (!response) entry else entry.copy(statusCode = rule.replacement.toIntOrNull() ?: entry.statusCode)
    }

    private fun rewriteHeaders(headers: Map<String, String>, rule: RewriteRule): Map<String, String> {
        val map = LinkedHashMap(headers)
        when (rule.action) {
            RewriteAction.SET, RewriteAction.ADD -> map[rule.key] = rule.replacement
            RewriteAction.REMOVE -> map.remove(rule.key)
            RewriteAction.REPLACE -> if (map.containsKey(rule.key)) map[rule.key] = rule.replacement
        }
        return map
    }

    private fun rewriteBody(body: ByteArray?, rule: RewriteRule): ByteArray? {
        body ?: return null
        val text = String(body, Charsets.UTF_8)
        return rewriteText(text, rule).toByteArray(Charsets.UTF_8)
    }

    private fun rewriteText(text: String, rule: RewriteRule): String = when (rule.action) {
        RewriteAction.REPLACE -> runCatching {
            if (rule.matcher.useRegex) text.replace(Regex(rule.matchValue), rule.replacement)
            else text.replace(rule.matchValue, rule.replacement)
        }.getOrDefault(text)
        RewriteAction.SET -> rule.replacement
        else -> text
    }
}
