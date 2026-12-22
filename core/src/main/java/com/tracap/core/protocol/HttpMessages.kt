package com.tracap.core.protocol

/** Parsed HTTP/1.x request line + headers + body. */
data class ParsedHttpRequest(
    val method: String,
    val target: String,
    val version: String,
    val headers: List<Pair<String, String>>,
    val body: ByteArray,
) {
    fun header(name: String): String? =
        headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

    val host: String? get() = header("Host")
    val isChunked: Boolean get() = header("Transfer-Encoding")?.contains("chunked", true) == true
    val contentLength: Long get() = header("Content-Length")?.toLongOrNull() ?: 0

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
}

/** Parsed HTTP/1.x status line + headers + body. */
data class ParsedHttpResponse(
    val version: String,
    val statusCode: Int,
    val reasonPhrase: String,
    val headers: List<Pair<String, String>>,
    val body: ByteArray,
) {
    fun header(name: String): String? =
        headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

    val isChunked: Boolean get() = header("Transfer-Encoding")?.contains("chunked", true) == true
    val contentLength: Long get() = header("Content-Length")?.toLongOrNull() ?: 0
    val isEventStream: Boolean get() = header("Content-Type")?.contains("text/event-stream", true) == true

    override fun equals(other: Any?) = this === other
    override fun hashCode() = System.identityHashCode(this)
}

/** Result of attempting to parse a message from a byte buffer. */
sealed interface HttpParseResult {
    data class Request(val request: ParsedHttpRequest, val consumed: Int) : HttpParseResult
    data class Response(val response: ParsedHttpResponse, val consumed: Int) : HttpParseResult
    /** Not enough bytes buffered yet; caller should read more and retry. */
    data object NeedMoreData : HttpParseResult
    data class Malformed(val reason: String) : HttpParseResult
}
