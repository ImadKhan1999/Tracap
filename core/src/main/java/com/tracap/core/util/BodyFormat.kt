package com.tracap.core.util

/** Lightweight content-type classification used to pick the right body viewer in the UI. */
object BodyFormat {

    enum class Kind { JSON, XML, HTML, IMAGE, FORM_URLENCODED, MULTIPART, PROTOBUF, TEXT, BINARY }

    fun classify(contentType: String?, body: ByteArray?): Kind {
        val ct = contentType?.lowercase().orEmpty()
        return when {
            ct.contains("json") -> Kind.JSON
            ct.contains("xml") -> Kind.XML
            ct.contains("html") -> Kind.HTML
            ct.startsWith("image/") -> Kind.IMAGE
            ct.contains("x-www-form-urlencoded") -> Kind.FORM_URLENCODED
            ct.contains("multipart/") -> Kind.MULTIPART
            ct.contains("grpc") || ct.contains("protobuf") -> Kind.PROTOBUF
            ct.startsWith("text/") -> Kind.TEXT
            body != null && looksBinary(body) -> Kind.BINARY
            else -> Kind.TEXT
        }
    }

    private fun looksBinary(body: ByteArray): Boolean {
        val sample = body.take(512)
        val nonText = sample.count { it < 9 || (it in 14..31) }
        return nonText > sample.size / 10
    }

    fun toHex(body: ByteArray, bytesPerLine: Int = 16): String = buildString {
        body.toList().chunked(bytesPerLine).forEachIndexed { i, chunk ->
            append("%08X  ".format(i * bytesPerLine))
            append(chunk.joinToString(" ") { "%02X".format(it) }.padEnd(bytesPerLine * 3))
            append("  ")
            append(chunk.joinToString("") { b -> if (b in 32..126) b.toInt().toChar().toString() else "." })
            append('\n')
        }
    }
}
