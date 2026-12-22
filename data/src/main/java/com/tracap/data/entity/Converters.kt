package com.tracap.data.entity

import androidx.room.TypeConverter

/** Room converters for header maps serialized as a compact newline/tab format. */
class Converters {
    @TypeConverter
    fun fromHeaderMap(map: Map<String, String>?): String =
        map?.entries?.joinToString("\n") { "${it.key}\t${it.value}" } ?: ""

    @TypeConverter
    fun toHeaderMap(data: String?): Map<String, String> {
        if (data.isNullOrEmpty()) return emptyMap()
        return data.split("\n").mapNotNull { line ->
            val idx = line.indexOf('\t')
            if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
        }.toMap()
    }
}
