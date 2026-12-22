package com.tracap.core.protocol

import com.tracap.data.model.DnsRecord

/** Parses DNS query/response messages (RFC 1035) from captured UDP:53 payloads. */
class DnsParser {

    private val typeNames = mapOf(
        1 to "A", 2 to "NS", 5 to "CNAME", 6 to "SOA", 12 to "PTR",
        15 to "MX", 16 to "TXT", 28 to "AAAA", 33 to "SRV", 65 to "HTTPS",
    )
    private val rcodeNames = mapOf(
        0 to "NOERROR", 1 to "FORMERR", 2 to "SERVFAIL", 3 to "NXDOMAIN", 5 to "REFUSED",
    )

    fun parse(data: ByteArray): DnsRecord? {
        if (data.size < 12) return null
        val flags = ((data[2].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
        val rcode = flags and 0x0F
        val qdCount = u16(data, 4)
        val anCount = u16(data, 6)
        if (qdCount < 1) return null

        var pos = 12
        val (qName, afterName) = readName(data, pos)
        pos = afterName
        if (pos + 4 > data.size) return null
        val qType = u16(data, pos)
        pos += 4

        val addresses = ArrayList<String>()
        var ttl = 0
        for (i in 0 until anCount) {
            if (pos + 2 > data.size) break
            val (_, afterAnsName) = readName(data, pos)
            pos = afterAnsName
            if (pos + 10 > data.size) break
            val type = u16(data, pos)
            ttl = ((data[pos + 4].toInt() and 0xFF) shl 24) or ((data[pos + 5].toInt() and 0xFF) shl 16) or
                ((data[pos + 6].toInt() and 0xFF) shl 8) or (data[pos + 7].toInt() and 0xFF)
            val rdLength = u16(data, pos + 8)
            val rdStart = pos + 10
            if (rdStart + rdLength > data.size) break
            when (type) {
                1 -> if (rdLength == 4) addresses += (0..3).joinToString(".") { (data[rdStart + it].toInt() and 0xFF).toString() }
                28 -> if (rdLength == 16) addresses += formatIpv6(data, rdStart)
            }
            pos = rdStart + rdLength
        }

        return DnsRecord(
            queryName = qName,
            recordType = typeNames[qType] ?: "TYPE$qType",
            resolvedAddresses = addresses,
            ttlSeconds = ttl,
            responseCode = rcodeNames[rcode] ?: "RCODE$rcode",
        )
    }

    private fun readName(data: ByteArray, start: Int): Pair<String, Int> {
        val labels = ArrayList<String>()
        var pos = start
        var jumped = false
        var afterPointer = start
        var guard = 0
        while (pos < data.size && guard++ < 128) {
            val len = data[pos].toInt() and 0xFF
            if (len == 0) { pos++; break }
            if (len and 0xC0 == 0xC0) {
                if (pos + 1 >= data.size) break
                val pointer = ((len and 0x3F) shl 8) or (data[pos + 1].toInt() and 0xFF)
                if (!jumped) afterPointer = pos + 2
                jumped = true
                pos = pointer
                continue
            }
            if (pos + 1 + len > data.size) break
            labels += String(data, pos + 1, len, Charsets.US_ASCII)
            pos += 1 + len
        }
        return labels.joinToString(".") to (if (jumped) afterPointer else pos)
    }

    private fun formatIpv6(data: ByteArray, start: Int): String =
        (0 until 8).joinToString(":") {
            Integer.toHexString(((data[start + it * 2].toInt() and 0xFF) shl 8) or (data[start + it * 2 + 1].toInt() and 0xFF))
        }

    private fun u16(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xFF) shl 8) or (data[at + 1].toInt() and 0xFF)
}
