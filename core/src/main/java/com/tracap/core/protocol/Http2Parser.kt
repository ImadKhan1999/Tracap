package com.tracap.core.protocol

import java.io.ByteArrayOutputStream

/**
 * HTTP/2 frame parser (RFC 7540). Decodes the 9-byte frame header and
 * recognizes the standard frame types. HPACK header-block decoding is
 * exposed via [Http2FrameType.HEADERS] payloads for a dedicated HPACK stage.
 */
class Http2Parser {

    companion object {
        val CONNECTION_PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        const val FRAME_HEADER_SIZE = 9
    }

    enum class Http2FrameType(val code: Int) {
        DATA(0x0), HEADERS(0x1), PRIORITY(0x2), RST_STREAM(0x3), SETTINGS(0x4),
        PUSH_PROMISE(0x5), PING(0x6), GOAWAY(0x7), WINDOW_UPDATE(0x8), CONTINUATION(0x9),
        UNKNOWN(-1);

        companion object {
            fun from(code: Int) = entries.firstOrNull { it.code == code } ?: UNKNOWN
        }
    }

    data class Http2Frame(
        val length: Int,
        val type: Http2FrameType,
        val flags: Int,
        val streamId: Int,
        val payload: ByteArray,
    ) {
        val endStream: Boolean get() = (type == Http2FrameType.DATA || type == Http2FrameType.HEADERS) && (flags and 0x1) != 0
        val endHeaders: Boolean get() = type == Http2FrameType.HEADERS && (flags and 0x4) != 0

        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }

    /** True if [buffer] begins with the client connection preface. */
    fun hasPreface(buffer: ByteArray): Boolean =
        buffer.size >= CONNECTION_PREFACE.size &&
            CONNECTION_PREFACE.indices.all { buffer[it] == CONNECTION_PREFACE[it] }

    /** Parses all complete frames available in [buffer]; returns frames + bytes consumed. */
    fun parseFrames(buffer: ByteArray, startOffset: Int = 0, length: Int = buffer.size): Pair<List<Http2Frame>, Int> {
        val frames = ArrayList<Http2Frame>()
        var pos = startOffset
        while (length - pos >= FRAME_HEADER_SIZE) {
            val len = ((buffer[pos].toInt() and 0xFF) shl 16) or
                ((buffer[pos + 1].toInt() and 0xFF) shl 8) or
                (buffer[pos + 2].toInt() and 0xFF)
            if (length - pos < FRAME_HEADER_SIZE + len) break
            val type = Http2FrameType.from(buffer[pos + 3].toInt() and 0xFF)
            val flags = buffer[pos + 4].toInt() and 0xFF
            val streamId = ((buffer[pos + 5].toInt() and 0x7F) shl 24) or
                ((buffer[pos + 6].toInt() and 0xFF) shl 16) or
                ((buffer[pos + 7].toInt() and 0xFF) shl 8) or
                (buffer[pos + 8].toInt() and 0xFF)
            val payloadStart = pos + FRAME_HEADER_SIZE
            val payload = buffer.copyOfRange(payloadStart, payloadStart + len)
            frames += Http2Frame(len, type, flags, streamId, payload)
            pos = payloadStart + len
        }
        return frames to pos
    }

    /** Parse SETTINGS frame payload into (id -> value) pairs. */
    fun parseSettings(frame: Http2Frame): Map<Int, Long> {
        if (frame.type != Http2FrameType.SETTINGS) return emptyMap()
        val out = LinkedHashMap<Int, Long>()
        var i = 0
        while (i + 6 <= frame.payload.size) {
            val id = ((frame.payload[i].toInt() and 0xFF) shl 8) or (frame.payload[i + 1].toInt() and 0xFF)
            val value = ((frame.payload[i + 2].toLong() and 0xFF) shl 24) or
                ((frame.payload[i + 3].toLong() and 0xFF) shl 16) or
                ((frame.payload[i + 4].toLong() and 0xFF) shl 8) or
                (frame.payload[i + 5].toLong() and 0xFF)
            out[id] = value
            i += 6
        }
        return out
    }

    /** Collect DATA payloads for a given stream into a single body buffer. */
    fun collectData(frames: List<Http2Frame>, streamId: Int): ByteArray {
        val out = ByteArrayOutputStream()
        frames.filter { it.type == Http2FrameType.DATA && it.streamId == streamId }
            .forEach { out.write(it.payload) }
        return out.toByteArray()
    }
}
