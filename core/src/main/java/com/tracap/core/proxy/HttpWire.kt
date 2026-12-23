package com.tracap.core.proxy

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.InflaterInputStream

/** Start line and headers of an HTTP/1.x message, with duplicates and order preserved. */
class HttpHead(val startLine: String, val headers: List<Pair<String, String>>) {
    fun header(name: String): String? = headers.firstOrNull { it.first.equals(name, true) }?.second
    fun headerHas(name: String, token: String): Boolean =
        headers.any { it.first.equals(name, true) && it.second.contains(token, true) }
}

/** How the length of a message body is determined. */
sealed interface Framing {
    data object None : Framing
    data class Length(val bytes: Long) : Framing
    data object Chunked : Framing
    data object UntilClose : Framing
}

/** Streaming HTTP/1.x reading and writing for the proxy. */
object HttpWire {
    private const val MAX_HEAD = 256 * 1024

    /** Reads one message head, or null if the peer closed the connection before sending any. */
    fun readHead(input: InputStream): HttpHead? {
        var budget = MAX_HEAD
        fun line(): String? {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0) return if (sb.isEmpty()) null else throw EOFException("truncated head")
                if (--budget < 0) throw IOException("HTTP head too large")
                if (b == '\n'.code) return sb.toString().removeSuffix("\r")
                sb.append(b.toChar())
            }
        }
        var start = line() ?: return null
        // Tolerate stray blank lines between messages (RFC 9112 section 2.2).
        while (start.isEmpty()) start = line() ?: return null
        val headers = ArrayList<Pair<String, String>>()
        while (true) {
            val l = line() ?: throw EOFException("truncated head")
            if (l.isEmpty()) break
            val idx = l.indexOf(':')
            if (idx > 0) headers += l.substring(0, idx).trim() to l.substring(idx + 1).trim()
        }
        return HttpHead(start, headers)
    }

    fun requestFraming(head: HttpHead): Framing = when {
        head.headerHas("Transfer-Encoding", "chunked") -> Framing.Chunked
        else -> length(head)?.let { if (it == 0L) Framing.None else Framing.Length(it) } ?: Framing.None
    }

    fun responseFraming(head: HttpHead, method: String, status: Int): Framing = when {
        method == "HEAD" || status in 100..199 || status == 204 || status == 304 -> Framing.None
        head.headerHas("Transfer-Encoding", "chunked") -> Framing.Chunked
        else -> length(head)?.let { Framing.Length(it) } ?: Framing.UntilClose
    }

    private fun length(head: HttpHead): Long? {
        val value = head.header("Content-Length") ?: return null
        return value.substringBefore(',').trim().toLongOrNull()?.takeIf { it >= 0 }
            ?: throw IOException("bad Content-Length")
    }

    fun body(input: InputStream, framing: Framing): InputStream = when (framing) {
        Framing.None -> ByteArrayInputStream(ByteArray(0))
        Framing.UntilClose -> input
        is Framing.Length -> LengthStream(input, framing.bytes)
        Framing.Chunked -> ChunkedStream(input)
    }

    /** Reads up to [max] bytes; stops early only at the end of the body. */
    fun readUpTo(input: InputStream, max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (out.size() < max) {
            val n = input.read(chunk, 0, minOf(chunk.size, max - out.size()))
            if (n < 0) break
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }

    fun writeHead(out: OutputStream, startLine: String, headers: List<Pair<String, String>>) {
        val sb = StringBuilder(startLine).append("\r\n")
        headers.forEach { (k, v) -> sb.append(k).append(": ").append(v).append("\r\n") }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
    }

    /** Copies [body] to [out] as it arrives, re-applying [framing]; [onData] sees every block. */
    suspend fun copyBody(
        body: InputStream, out: OutputStream, framing: Framing, onData: suspend (ByteArray, Int) -> Unit,
    ) {
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val n = body.read(chunk)
            if (n < 0) break
            if (n == 0) continue
            onData(chunk, n)
            if (framing == Framing.Chunked) out.write("${n.toString(16)}\r\n".toByteArray())
            out.write(chunk, 0, n)
            if (framing == Framing.Chunked) out.write("\r\n".toByteArray())
            out.flush()
        }
        if (framing == Framing.Chunked) out.write("0\r\n\r\n".toByteArray())
        out.flush()
    }

    /** Undoes gzip/deflate for display. Returns null if the encoding is unsupported or corrupt. */
    fun decode(body: ByteArray, encoding: String?, max: Int): ByteArray? {
        val source = ByteArrayInputStream(body)
        val out = ByteArrayOutputStream()
        try {
            val stream = when (encoding?.trim()?.lowercase()) {
                null, "", "identity" -> return body
                "gzip", "x-gzip" -> GZIPInputStream(source)
                "deflate" -> InflaterInputStream(source)
                else -> return null
            }
            val chunk = ByteArray(16 * 1024)
            while (out.size() < max) {
                val n = stream.read(chunk, 0, minOf(chunk.size, max - out.size()))
                if (n < 0) break
                out.write(chunk, 0, n)
            }
        } catch (_: IOException) {
            // A body cut at the capture limit still decodes up to the cut.
            if (out.size() == 0) return null
        }
        return out.toByteArray()
    }

    private class LengthStream(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left == 0L) return -1
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw EOFException("body ended early")
            left -= n
            return n
        }
    }

    private class ChunkedStream(private val input: InputStream) : InputStream() {
        private var left = 0L
        private var first = true
        private var done = false

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (done) return -1
            if (left == 0L) {
                if (!first) line()
                first = false
                left = line().substringBefore(';').trim().toLongOrNull(16) ?: throw IOException("bad chunk size")
                if (left == 0L) {
                    while (line().isNotEmpty()) { /* trailers */ }
                    done = true
                    return -1
                }
            }
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n < 0) throw EOFException("chunk ended early")
            left -= n
            return n
        }

        private fun line(): String {
            val sb = StringBuilder()
            while (true) {
                val c = input.read()
                if (c < 0) throw EOFException("chunk ended early")
                if (c == '\n'.code) return sb.toString().removeSuffix("\r")
                if (sb.length > 8192) throw IOException("chunk header too long")
                sb.append(c.toChar())
            }
        }
    }
}
