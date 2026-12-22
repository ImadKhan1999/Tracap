package com.tracap.data.export

import com.tracap.data.model.TrafficEntry

/** Renders a [TrafficEntry] request as a copy-pasteable cURL command. */
object CurlExporter {

    fun toCurl(e: TrafficEntry): String {
        val sb = StringBuilder("curl -X ${e.method} ")
        sb.append(quote(e.url))
        e.requestHeaders.forEach { (k, v) ->
            sb.append(" \\\n  -H ").append(quote("$k: $v"))
        }
        e.requestBody?.let { body ->
            if (body.isNotEmpty()) {
                sb.append(" \\\n  --data-raw ").append(quote(String(body, Charsets.UTF_8)))
            }
        }
        return sb.toString()
    }

    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
