package com.tracap.core.rules

import com.tracap.data.model.RuleMatcher
import com.tracap.data.model.TrafficEntry

/** Evaluates a [RuleMatcher] against a [TrafficEntry]. */
object RuleMatching {

    fun matches(matcher: RuleMatcher, entry: TrafficEntry): Boolean =
        matchPart(matcher.hostPattern, entry.host, matcher.useRegex) &&
            matchPart(matcher.pathPattern, entry.path, matcher.useRegex) &&
            matchPart(matcher.methodPattern, entry.method, matcher.useRegex)

    private fun matchPart(pattern: String, value: String, useRegex: Boolean): Boolean {
        if (pattern == "*" || pattern.isEmpty()) return true
        return if (useRegex) {
            runCatching { Regex(pattern).containsMatchIn(value) }.getOrDefault(false)
        } else {
            globToRegex(pattern).matches(value)
        }
    }

    private val cache = HashMap<String, Regex>()
    private fun globToRegex(glob: String): Regex = cache.getOrPut(glob) {
        val sb = StringBuilder("^")
        for (c in glob) when (c) {
            '*' -> sb.append(".*")
            '?' -> sb.append('.')
            '.', '(', ')', '+', '|', '^', '$', '@', '%', '{', '}', '[', ']', '\\' -> sb.append('\\').append(c)
            else -> sb.append(c)
        }
        sb.append('$')
        Regex(sb.toString(), RegexOption.IGNORE_CASE)
    }
}
