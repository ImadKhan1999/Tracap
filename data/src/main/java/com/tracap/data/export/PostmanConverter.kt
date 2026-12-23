package com.tracap.data.export

import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Converts captured traffic to/from a Postman Collection v2.1 document. */
object PostmanConverter {

    fun export(entries: List<TrafficEntry>, name: String = "Tracap Export"): String {
        val root = JSONObject()
        root.put("info", JSONObject()
            .put("name", name)
            .put("schema", "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"))
        val items = JSONArray()
        entries.forEach { items.put(itemJson(it)) }
        root.put("item", items)
        return root.toString(2)
    }

    private fun itemJson(e: TrafficEntry): JSONObject {
        val request = JSONObject()
        request.put("method", e.method)
        val headers = JSONArray()
        e.requestHeaders.forEach { (k, v) ->
            headers.put(JSONObject().put("key", k).put("value", v))
        }
        request.put("header", headers)
        request.put("url", urlJson(e))
        e.requestBody?.takeIf { it.isNotEmpty() }?.let {
            request.put("body", JSONObject().put("mode", "raw").put("raw", String(it, Charsets.UTF_8)))
        }
        return JSONObject().put("name", "${e.method} ${e.path}").put("request", request)
    }

    private fun urlJson(e: TrafficEntry): JSONObject {
        val url = JSONObject()
        url.put("raw", e.url)
        url.put("protocol", e.scheme)
        url.put("host", JSONArray(e.host.split(".")))
        val pathOnly = e.path.substringBefore('?')
        url.put("path", JSONArray(pathOnly.trim('/').split("/").filter { it.isNotEmpty() }))
        return url
    }

    fun import(json: String): List<TrafficEntry> {
        val root = JSONObject(json)
        val result = ArrayList<TrafficEntry>()
        collectItems(root.optJSONArray("item"), result)
        return result
    }

    private fun collectItems(items: JSONArray?, out: MutableList<TrafficEntry>) {
        items ?: return
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val children = item.optJSONArray("item")
            if (children != null) {
                collectItems(children, out)
                continue
            }
            val request = item.optJSONObject("request") ?: continue
            out += parseRequest(request)
        }
    }

    private fun parseRequest(request: JSONObject): TrafficEntry {
        val rawUrl = when (val u = request.opt("url")) {
            is String -> u
            is JSONObject -> u.optString("raw")
            else -> ""
        }
        val uri = runCatching { URI(rawUrl) }.getOrNull()
        val headers = LinkedHashMap<String, String>()
        request.optJSONArray("header")?.let { arr ->
            for (i in 0 until arr.length()) {
                val h = arr.getJSONObject(i)
                headers[h.optString("key")] = h.optString("value")
            }
        }
        val body = request.optJSONObject("body")?.optString("raw")?.toByteArray()
        return TrafficEntry(
            protocol = Protocol.HTTP_1_1,
            state = TrafficState.PENDING,
            method = request.optString("method", "GET"),
            scheme = uri?.scheme ?: "https",
            host = uri?.host ?: "",
            port = uri?.port?.takeIf { it > 0 } ?: 443,
            path = uri?.rawPath?.ifEmpty { "/" } ?: "/",
            requestHeaders = headers,
            requestBody = body,
            requestSize = body?.size?.toLong() ?: 0,
        )
    }
}
