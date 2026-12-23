package com.tracap.core.rules

import com.tracap.data.model.CookieEntry
import com.tracap.data.model.TrafficEntry

/**
 * Tracks cookies per domain by observing request `Cookie` and response `Set-Cookie`
 * headers, and exposes parse/serialize helpers for the Cookie Manager UI.
 */
class CookieManager {

    /** Parse `Set-Cookie` response headers from an exchange into [CookieEntry] records. */
    fun fromResponse(entry: TrafficEntry): List<CookieEntry> {
        val setCookies = entry.responseHeaders.filterKeys { it.equals("Set-Cookie", true) }.values.flatMap { it.split('\n') }
        return setCookies.mapNotNull { parseSetCookie(it, entry.host) }
    }

    fun parseSetCookie(header: String, domain: String): CookieEntry? {
        val parts = header.split(";").map { it.trim() }
        val nameValue = parts.firstOrNull()?.split("=", limit = 2) ?: return null
        if (nameValue.size < 2) return null
        var path = "/"
        var cookieDomain = domain
        var expires = 0L
        var secure = false
        var httpOnly = false
        var sameSite: String? = null
        parts.drop(1).forEach { attr ->
            val kv = attr.split("=", limit = 2)
            when (kv[0].lowercase()) {
                "path" -> path = kv.getOrElse(1) { "/" }
                "domain" -> cookieDomain = kv.getOrElse(1) { domain }
                "max-age" -> expires = System.currentTimeMillis() + (kv.getOrNull(1)?.toLongOrNull() ?: 0) * 1000
                "secure" -> secure = true
                "httponly" -> httpOnly = true
                "samesite" -> sameSite = kv.getOrNull(1)
            }
        }
        return CookieEntry(
            domain = cookieDomain, name = nameValue[0], value = nameValue[1],
            path = path, expiresAtMs = expires, secure = secure, httpOnly = httpOnly, sameSite = sameSite,
        )
    }

    /** Serialize cookies for a domain into a `Cookie` request header value. */
    fun toCookieHeader(cookies: List<CookieEntry>): String =
        cookies.joinToString("; ") { "${it.name}=${it.value}" }

    /** Parse an inbound `Cookie` request header into name/value pairs. */
    fun parseRequestCookies(header: String): List<Pair<String, String>> =
        header.split(";").mapNotNull {
            val kv = it.trim().split("=", limit = 2)
            if (kv.size == 2) kv[0] to kv[1] else null
        }
}
