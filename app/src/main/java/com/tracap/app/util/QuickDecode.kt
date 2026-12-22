package com.tracap.app.util

import android.util.Base64
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/** Select-and-decode/encode helpers: Base64, URL, JWT, gzip, unicode, HTML entities. */
object QuickDecode {

    fun base64Decode(input: String): String =
        runCatching { String(Base64.decode(input, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault("<invalid base64>")

    fun base64Encode(input: String): String =
        Base64.encodeToString(input.toByteArray(), Base64.NO_WRAP)

    fun urlDecode(input: String): String = runCatching { URLDecoder.decode(input, "UTF-8") }.getOrDefault(input)
    fun urlEncode(input: String): String = runCatching { URLEncoder.encode(input, "UTF-8") }.getOrDefault(input)

    /** Decode the header + payload of a JWT (signature left intact, not verified). */
    fun jwtDecode(token: String): String {
        val parts = token.trim().split(".")
        if (parts.size < 2) return "<not a JWT>"
        val header = base64Decode(parts[0])
        val payload = base64Decode(parts[1])
        return "HEADER:\n$header\n\nPAYLOAD:\n$payload"
    }

    fun gzipDecompress(data: ByteArray): String = runCatching {
        GZIPInputStream(data.inputStream()).bufferedReader().readText()
    }.getOrDefault("<not gzip>")

    fun unicodeUnescape(input: String): String =
        Regex("\\\\u([0-9a-fA-F]{4})").replace(input) { m -> m.groupValues[1].toInt(16).toChar().toString() }

    fun htmlEntityDecode(input: String): String = input
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
}
