package com.tracap.core.rules

import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import java.net.URI

/**
 * Builds an HTTP(S) request from scratch (method, URL, headers, body, auth) and
 * sends it — a built-in Postman-style composer.
 */
class RequestComposer(private val sender: RequestSender = RequestSender()) {

    sealed interface Auth {
        data object None : Auth
        data class Basic(val user: String, val pass: String) : Auth
        data class Bearer(val token: String) : Auth
        data class Custom(val headerName: String, val headerValue: String) : Auth
    }

    fun build(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        auth: Auth = Auth.None,
    ): TrafficEntry {
        val uri = URI(url)
        val merged = LinkedHashMap(headers)
        when (auth) {
            is Auth.Basic -> {
                val token = android.util.Base64.encodeToString(
                    "${auth.user}:${auth.pass}".toByteArray(), android.util.Base64.NO_WRAP,
                )
                merged["Authorization"] = "Basic $token"
            }
            is Auth.Bearer -> merged["Authorization"] = "Bearer ${auth.token}"
            is Auth.Custom -> merged[auth.headerName] = auth.headerValue
            Auth.None -> Unit
        }
        val bodyBytes = body?.toByteArray(Charsets.UTF_8)
        return TrafficEntry(
            protocol = Protocol.HTTP_1_1,
            state = TrafficState.PENDING,
            method = method,
            scheme = uri.scheme ?: "https",
            host = uri.host ?: "",
            port = uri.port.takeIf { it > 0 } ?: if (uri.scheme == "http") 80 else 443,
            path = (uri.rawPath?.ifEmpty { "/" } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: ""),
            requestHeaders = merged,
            requestBody = bodyBytes,
            requestSize = bodyBytes?.size?.toLong() ?: 0,
        )
    }

    suspend fun send(entry: TrafficEntry): TrafficEntry = sender.send(entry)
}
