package com.tracap.data.har

import com.tracap.data.model.TrafficEntry
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Serializes captured [TrafficEntry] items into HAR 1.2 (HTTP Archive) JSON. */
class HarExporter {

    fun export(entries: List<TrafficEntry>, creator: String = "Tracap"): String {
        val log = JSONObject()
        log.put("version", "1.2")
        log.put("creator", JSONObject().put("name", creator).put("version", "1.0"))
        val arr = JSONArray()
        entries.forEach { arr.put(entryToJson(it)) }
        log.put("entries", arr)
        return JSONObject().put("log", log).toString(2)
    }

    private fun entryToJson(e: TrafficEntry): JSONObject {
        val o = JSONObject()
        o.put("startedDateTime", iso(e.startTimeMs))
        o.put("time", e.durationMs)
        o.put("request", requestJson(e))
        o.put("response", responseJson(e))
        o.put("cache", JSONObject())
        o.put("timings", JSONObject().put("send", 0).put("wait", e.durationMs).put("receive", 0))
        o.put("serverIPAddress", e.remoteAddress)
        return o
    }

    private fun requestJson(e: TrafficEntry): JSONObject = JSONObject().apply {
        put("method", e.method)
        put("url", e.url)
        put("httpVersion", httpVersion(e))
        put("headers", headersJson(e.requestHeaders))
        put("queryString", queryJson(e.path))
        put("headersSize", -1)
        put("bodySize", e.requestSize)
        e.requestBody?.let {
            put("postData", JSONObject()
                .put("mimeType", e.requestHeaders["Content-Type"] ?: "application/octet-stream")
                .put("text", String(it, Charsets.UTF_8)))
        }
    }

    private fun responseJson(e: TrafficEntry): JSONObject = JSONObject().apply {
        put("status", e.statusCode)
        put("statusText", e.statusMessage)
        put("httpVersion", httpVersion(e))
        put("headers", headersJson(e.responseHeaders))
        put("cookies", JSONArray())
        put("content", JSONObject()
            .put("size", e.responseSize)
            .put("mimeType", e.responseHeaders["Content-Type"] ?: "")
            .put("text", e.responseBody?.let { String(it, Charsets.UTF_8) } ?: ""))
        put("redirectURL", e.responseHeaders["Location"] ?: "")
        put("headersSize", -1)
        put("bodySize", e.responseSize)
    }

    private fun headersJson(headers: Map<String, String>): JSONArray = JSONArray().apply {
        headers.forEach { (k, v) -> put(JSONObject().put("name", k).put("value", v)) }
    }

    private fun queryJson(path: String): JSONArray = JSONArray().apply {
        val q = path.substringAfter('?', "")
        if (q.isEmpty()) return@apply
        q.split("&").forEach { pair ->
            val k = pair.substringBefore('=')
            val v = pair.substringAfter('=', "")
            put(JSONObject().put("name", k).put("value", v))
        }
    }

    private fun httpVersion(e: TrafficEntry): String = when (e.protocol.name) {
        "HTTP_2" -> "HTTP/2.0"
        "HTTP_1_0" -> "HTTP/1.0"
        else -> "HTTP/1.1"
    }

    private fun iso(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(ms)
    }
}
