package com.tracap.core.rules

import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends an app-initiated HTTP(S) request described by a [TrafficEntry] and returns a
 * completed entry with the response. Shared by Repeater, Composer, and Replay.
 */
class RequestSender {

    suspend fun send(entry: TrafficEntry, timeoutMs: Int = 30_000): TrafficEntry = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val connection = (URL(entry.url).openConnection() as HttpURLConnection).apply {
            requestMethod = entry.method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = false
            entry.requestHeaders.forEach { (k, v) -> if (!k.equals("Host", true)) setRequestProperty(k, v) }
            entry.requestBody?.takeIf { it.isNotEmpty() }?.let {
                doOutput = true
                outputStream.use { os -> os.write(it) }
            }
        }
        try {
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val body = stream?.readBytes() ?: ByteArray(0)
            val headers = connection.headerFields
                .filterKeys { it != null }
                .mapValues { it.value.joinToString(", ") }
            entry.copy(
                protocol = Protocol.HTTP_1_1,
                statusCode = code,
                statusMessage = connection.responseMessage ?: "",
                responseHeaders = headers,
                responseBody = body,
                responseSize = body.size.toLong(),
                startTimeMs = start,
                endTimeMs = System.currentTimeMillis(),
                state = TrafficState.COMPLETE,
            )
        } catch (e: Exception) {
            entry.copy(
                state = TrafficState.FAILED,
                statusMessage = e.message ?: "request failed",
                startTimeMs = start,
                endTimeMs = System.currentTimeMillis(),
            )
        } finally {
            connection.disconnect()
        }
    }
}
