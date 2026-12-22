package com.tracap.data.har

import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import org.json.JSONObject
import java.net.URI

/** Parses a HAR 1.2 document back into [TrafficEntry] domain models. */
class HarImporter {

    fun import(json: String): List<TrafficEntry> {
        val root = JSONObject(json)
        val log = root.getJSONObject("log")
        val entries = log.optJSONArray("entries") ?: return emptyList()
        val result = ArrayList<TrafficEntry>(entries.length())
        for (i in 0 until entries.length()) {
            result += parseEntry(entries.getJSONObject(i))
        }
        return result
    }

    private fun parseEntry(o: JSONObject): TrafficEntry {
        val req = o.getJSONObject("request")
        val resp = o.optJSONObject("response") ?: JSONObject()
        val uri = runCatching { URI(req.getString("url")) }.getOrNull()
        val reqHeaders = parseHeaders(req)
        val respHeaders = parseHeaders(resp)
        val reqBody = req.optJSONObject("postData")?.optString("text")?.toByteArray()
        val respBody = resp.optJSONObject("content")?.optString("text")?.toByteArray()
        return TrafficEntry(
            protocol = if (req.optString("httpVersion").contains("2")) Protocol.HTTP_2 else Protocol.HTTP_1_1,
            state = TrafficState.COMPLETE,
            method = req.optString("method", "GET"),
            scheme = uri?.scheme ?: "https",
            host = uri?.host ?: "",
            port = uri?.port?.takeIf { it > 0 } ?: 443,
            path = uri?.rawPath?.ifEmpty { "/" } ?: "/",
            statusCode = resp.optInt("status"),
            statusMessage = resp.optString("statusText"),
            requestHeaders = reqHeaders,
            responseHeaders = respHeaders,
            requestBody = reqBody,
            responseBody = respBody,
            requestSize = reqBody?.size?.toLong() ?: 0,
            responseSize = respBody?.size?.toLong() ?: 0,
            startTimeMs = System.currentTimeMillis(),
            endTimeMs = System.currentTimeMillis() + o.optLong("time"),
        )
    }

    private fun parseHeaders(o: JSONObject): Map<String, String> {
        val arr = o.optJSONArray("headers") ?: return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (i in 0 until arr.length()) {
            val h = arr.getJSONObject(i)
            map[h.optString("name")] = h.optString("value")
        }
        return map
    }
}
