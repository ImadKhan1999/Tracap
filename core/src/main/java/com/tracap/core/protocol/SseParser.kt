package com.tracap.core.protocol

/** Server-Sent Events stream parser (W3C EventSource wire format). */
class SseParser {

    data class SseEvent(
        val id: String? = null,
        val event: String? = null,
        val data: String = "",
        val retryMs: Long? = null,
    )

    private val buffer = StringBuilder()

    /** Feed a chunk of decoded response bytes; returns any events now complete. */
    fun feed(chunk: ByteArray): List<SseEvent> = feed(String(chunk, Charsets.UTF_8))

    fun feed(text: String): List<SseEvent> {
        buffer.append(text.replace("\r\n", "\n").replace('\r', '\n'))
        val events = ArrayList<SseEvent>()
        while (true) {
            val sep = buffer.indexOf("\n\n")
            if (sep < 0) break
            val block = buffer.substring(0, sep)
            buffer.delete(0, sep + 2)
            parseBlock(block)?.let { events += it }
        }
        return events
    }

    private fun parseBlock(block: String): SseEvent? {
        if (block.isBlank()) return null
        var id: String? = null
        var event: String? = null
        var retry: Long? = null
        val data = StringBuilder()
        for (line in block.split("\n")) {
            if (line.startsWith(":")) continue
            val field = line.substringBefore(':')
            val value = line.substringAfter(':', "").removePrefix(" ")
            when (field) {
                "id" -> id = value
                "event" -> event = value
                "retry" -> retry = value.toLongOrNull()
                "data" -> { if (data.isNotEmpty()) data.append('\n'); data.append(value) }
            }
        }
        return SseEvent(id, event, data.toString(), retry)
    }
}
