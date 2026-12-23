package com.tracap.core.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Detects whether the device is rooted. This NEVER grants or escalates root — it only
 * reports what is already present (su binary, Magisk). Detection is read-only.
 */
class RootDetector {

    private val suPaths = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su",
        "/vendor/bin/su", "/system/sbin/su", "/data/local/xbin/su", "/data/local/bin/su",
    )
    private val magiskPaths = listOf(
        "/sbin/.magisk", "/data/adb/magisk", "/data/adb/modules", "/system/bin/magisk",
    )
    private val kernelSuPaths = listOf(
        "/data/adb/ksud", "/data/adb/ksu",
    )
    private val apatchPaths = listOf(
        "/data/adb/apd", "/data/adb/ap",
    )

    data class RootStatus(
        val isRooted: Boolean,
        val hasSuBinary: Boolean,
        val hasMagisk: Boolean,
        val hasKernelSu: Boolean = false,
        val hasApatch: Boolean = false,
        val suReachable: Boolean,
    )

    suspend fun detect(): RootStatus = withContext(Dispatchers.IO) {
        val suBinary = suPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val magisk = magiskPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val kernelSu = kernelSuPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val apatch = apatchPaths.any { runCatching { File(it).exists() }.getOrDefault(false) }
        val reachable = suBinary && canRunSu()
        RootStatus(
            isRooted = reachable || magisk || kernelSu || apatch,
            hasSuBinary = suBinary,
            hasMagisk = magisk,
            hasKernelSu = kernelSu,
            hasApatch = apatch,
            suReachable = reachable,
        )
    }

    /** Attempt a trivial `id` through su with a hard timeout so a broken su never hangs the app. */
    private suspend fun canRunSu(): Boolean = withTimeoutOrNull(2_000) {
        withContext(Dispatchers.IO) {
            runCatching {
                val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                process.waitFor()
                output.contains("uid=0")
            }.getOrDefault(false)
        }
    } ?: false
}
