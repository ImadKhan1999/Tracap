package com.tracap.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatting {
    fun bytes(size: Long): String = when {
        size < 1024 -> "$size B"
        size < 1024 * 1024 -> "%.1f KB".format(size / 1024.0)
        size < 1024L * 1024 * 1024 -> "%.1f MB".format(size / (1024.0 * 1024))
        else -> "%.2f GB".format(size / (1024.0 * 1024 * 1024))
    }

    fun duration(ms: Long): String = when {
        ms < 1000 -> "$ms ms"
        else -> "%.2f s".format(ms / 1000.0)
    }

    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    fun time(ms: Long): String = timeFmt.format(Date(ms))
}
