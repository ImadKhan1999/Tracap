package com.tracap.core.protocol

/** WebSocket frame decoder (RFC 6455). */
class WebSocketParser {

    enum class Opcode(val code: Int) {
        CONTINUATION(0x0), TEXT(0x1), BINARY(0x2), CLOSE(0x8), PING(0x9), PONG(0xA), UNKNOWN(-1);
        companion object { fun from(c: Int) = entries.firstOrNull { it.code == c } ?: UNKNOWN }
    }

    data class WebSocketFrame(
        val fin: Boolean,
        val opcode: Opcode,
        val masked: Boolean,
        val payload: ByteArray,
        val consumed: Int,
    ) {
        val textOrNull: String? get() = if (opcode == Opcode.TEXT) String(payload, Charsets.UTF_8) else null
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }

    /** Decode a single frame from [buffer] at [offset], or null if incomplete. */
    fun decode(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): WebSocketFrame? {
        if (length - offset < 2) return null
        var pos = offset
        val b0 = buffer[pos].toInt() and 0xFF
        val b1 = buffer[pos + 1].toInt() and 0xFF
        pos += 2
        val fin = (b0 and 0x80) != 0
        val opcode = Opcode.from(b0 and 0x0F)
        val masked = (b1 and 0x80) != 0
        var payloadLen = (b1 and 0x7F).toLong()
        when (payloadLen.toInt()) {
            126 -> {
                if (length - pos < 2) return null
                payloadLen = ((buffer[pos].toLong() and 0xFF) shl 8) or (buffer[pos + 1].toLong() and 0xFF)
                pos += 2
            }
            127 -> {
                if (length - pos < 8) return null
                payloadLen = 0
                for (i in 0 until 8) payloadLen = (payloadLen shl 8) or (buffer[pos + i].toLong() and 0xFF)
                pos += 8
            }
        }
        val mask = if (masked) {
            if (length - pos < 4) return null
            buffer.copyOfRange(pos, pos + 4).also { pos += 4 }
        } else null
        if (length - pos < payloadLen) return null
        val raw = buffer.copyOfRange(pos, pos + payloadLen.toInt())
        if (mask != null) for (i in raw.indices) raw[i] = (raw[i].toInt() xor mask[i % 4].toInt()).toByte()
        pos += payloadLen.toInt()
        return WebSocketFrame(fin, opcode, masked, raw, pos - offset)
    }

    /** Decode as many consecutive frames as are complete in [buffer]. */
    fun decodeAll(buffer: ByteArray, length: Int = buffer.size): List<WebSocketFrame> {
        val frames = ArrayList<WebSocketFrame>()
        var pos = 0
        while (pos < length) {
            val frame = decode(buffer, pos, length) ?: break
            frames += frame
            pos += frame.consumed
        }
        return frames
    }
}
