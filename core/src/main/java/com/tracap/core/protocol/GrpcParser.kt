package com.tracap.core.protocol

/**
 * gRPC message framing over HTTP/2 DATA payloads. Each gRPC message is a
 * 1-byte compression flag + 4-byte big-endian length + message bytes.
 * Protobuf field decoding is provided at a shallow level (field number + wire type).
 */
class GrpcParser {

    data class GrpcMessage(val compressed: Boolean, val payload: ByteArray) {
        override fun equals(other: Any?) = this === other
        override fun hashCode() = System.identityHashCode(this)
    }

    data class ProtoField(val fieldNumber: Int, val wireType: Int, val value: Any)

    fun parseMessages(data: ByteArray): List<GrpcMessage> {
        val messages = ArrayList<GrpcMessage>()
        var pos = 0
        while (pos + 5 <= data.size) {
            val compressed = data[pos].toInt() != 0
            val len = ((data[pos + 1].toInt() and 0xFF) shl 24) or
                ((data[pos + 2].toInt() and 0xFF) shl 16) or
                ((data[pos + 3].toInt() and 0xFF) shl 8) or
                (data[pos + 4].toInt() and 0xFF)
            if (pos + 5 + len > data.size) break
            messages += GrpcMessage(compressed, data.copyOfRange(pos + 5, pos + 5 + len))
            pos += 5 + len
        }
        return messages
    }

    /** Shallow protobuf decode: returns top-level fields with wire type + raw value. */
    fun decodeProto(bytes: ByteArray): List<ProtoField> {
        val fields = ArrayList<ProtoField>()
        var pos = 0
        try {
            while (pos < bytes.size) {
                val (tag, tagLen) = readVarint(bytes, pos)
                pos += tagLen
                val fieldNumber = (tag ushr 3).toInt()
                val wireType = (tag and 0x7).toInt()
                when (wireType) {
                    0 -> { val (v, l) = readVarint(bytes, pos); pos += l; fields += ProtoField(fieldNumber, 0, v) }
                    1 -> { fields += ProtoField(fieldNumber, 1, bytes.copyOfRange(pos, pos + 8)); pos += 8 }
                    2 -> {
                        val (len, l) = readVarint(bytes, pos); pos += l
                        val end = (pos + len.toInt()).coerceAtMost(bytes.size)
                        fields += ProtoField(fieldNumber, 2, bytes.copyOfRange(pos, end)); pos = end
                    }
                    5 -> { fields += ProtoField(fieldNumber, 5, bytes.copyOfRange(pos, pos + 4)); pos += 4 }
                    else -> return fields
                }
            }
        } catch (_: IndexOutOfBoundsException) {
            // Return whatever was decoded before running past the buffer.
        }
        return fields
    }

    private fun readVarint(bytes: ByteArray, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = start
        while (pos < bytes.size) {
            val b = bytes[pos].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            pos++
            if (b and 0x80 == 0) break
            shift += 7
        }
        return result to (pos - start)
    }
}
