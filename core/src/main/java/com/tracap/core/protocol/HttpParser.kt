package com.tracap.core.protocol

/**
 * Incremental HTTP/1.x parser. Operates on a byte buffer, returning
 * [HttpParseResult.NeedMoreData] until a full message (head + body) is available.
 */
class HttpParser {

    private val crlfcrlf = byteArrayOf(13, 10, 13, 10)

    fun parseRequest(buffer: ByteArray, length: Int = buffer.size): HttpParseResult {
        val headEnd = indexOf(buffer, crlfcrlf, length)
        if (headEnd < 0) return HttpParseResult.NeedMoreData
        val head = String(buffer, 0, headEnd, Charsets.ISO_8859_1)
        val lines = head.split("\r\n")
        val requestLine = lines.firstOrNull()?.split(" ") ?: return HttpParseResult.Malformed("no request line")
        if (requestLine.size < 3) return HttpParseResult.Malformed("bad request line")
        val headers = parseHeaders(lines.drop(1))
        val bodyStart = headEnd + 4
        val (body, consumed) = readBody(buffer, bodyStart, length, headers) ?: return HttpParseResult.NeedMoreData
        return HttpParseResult.Request(
            ParsedHttpRequest(requestLine[0], requestLine[1], requestLine[2], headers, body),
            consumed,
        )
    }

    fun parseResponse(buffer: ByteArray, length: Int = buffer.size): HttpParseResult {
        val headEnd = indexOf(buffer, crlfcrlf, length)
        if (headEnd < 0) return HttpParseResult.NeedMoreData
        val head = String(buffer, 0, headEnd, Charsets.ISO_8859_1)
        val lines = head.split("\r\n")
        val statusLine = lines.firstOrNull()?.split(" ", limit = 3)
            ?: return HttpParseResult.Malformed("no status line")
        if (statusLine.size < 2) return HttpParseResult.Malformed("bad status line")
        val code = statusLine[1].toIntOrNull() ?: return HttpParseResult.Malformed("bad status code")
        val headers = parseHeaders(lines.drop(1))
        val bodyStart = headEnd + 4
        val (body, consumed) = readBody(buffer, bodyStart, length, headers) ?: return HttpParseResult.NeedMoreData
        return HttpParseResult.Response(
            ParsedHttpResponse(statusLine[0], code, statusLine.getOrElse(2) { "" }, headers, body),
            consumed,
        )
    }

    private fun parseHeaders(lines: List<String>): List<Pair<String, String>> =
        lines.filter { it.isNotEmpty() }.mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }

    /** Returns body bytes + total bytes consumed, or null if more data is required. */
    private fun readBody(
        buffer: ByteArray,
        start: Int,
        length: Int,
        headers: List<Pair<String, String>>,
    ): Pair<ByteArray, Int>? {
        val chunked = headers.any { it.first.equals("Transfer-Encoding", true) && it.second.contains("chunked", true) }
        if (chunked) return readChunked(buffer, start, length)
        val contentLength = headers.firstOrNull { it.first.equals("Content-Length", true) }
            ?.second?.toLongOrNull()?.toInt() ?: 0
        if (contentLength == 0) return ByteArray(0) to start
        val available = length - start
        if (available < contentLength) return null
        return buffer.copyOfRange(start, start + contentLength) to (start + contentLength)
    }

    private fun readChunked(buffer: ByteArray, start: Int, length: Int): Pair<ByteArray, Int>? {
        val out = java.io.ByteArrayOutputStream()
        var pos = start
        while (true) {
            val lineEnd = indexOfCrlf(buffer, pos, length)
            if (lineEnd < 0) return null
            val sizeLine = String(buffer, pos, lineEnd - pos, Charsets.ISO_8859_1).trim().substringBefore(';')
            val size = sizeLine.toIntOrNull(16) ?: return Pair(out.toByteArray(), pos)
            pos = lineEnd + 2
            if (size == 0) return out.toByteArray() to (pos + 2).coerceAtMost(length)
            if (length - pos < size + 2) return null
            out.write(buffer, pos, size)
            pos += size + 2
        }
    }

    private fun indexOfCrlf(data: ByteArray, from: Int, length: Int): Int {
        var i = from
        while (i < length - 1) {
            if (data[i] == 13.toByte() && data[i + 1] == 10.toByte()) return i
            i++
        }
        return -1
    }

    private fun indexOf(data: ByteArray, pattern: ByteArray, length: Int): Int {
        outer@ for (i in 0..length - pattern.size) {
            for (j in pattern.indices) if (data[i + j] != pattern[j]) continue@outer
            return i
        }
        return -1
    }
}
