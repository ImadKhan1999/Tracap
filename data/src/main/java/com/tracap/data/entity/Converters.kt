package com.tracap.data.entity

import androidx.room.TypeConverter

/**
 * Room converters for header maps serialized as a compact newline/tab format. Newlines inside
 * values (repeated Set-Cookie headers) are stored as carriage returns, which headers cannot contain.
 */
class Converters {
    @TypeConverter
    fun fromHeaderMap(map: Map<String, String>?): String =
        map?.entries?.joinToString("\n") { "${it.key}\t${it.value.replace('\n', '\r')}" } ?: ""

    @TypeConverter
    fun toHeaderMap(data: String?): Map<String, String> {
        if (data.isNullOrEmpty()) return emptyMap()
        return data.split("\n").mapNotNull { line ->
            val idx = line.indexOf('\t')
            if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1).replace('\r', '\n')
        }.toMap()
    }
}
