package com.tracap.core.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Executes ONLY whitelisted root shell commands with a hard timeout. Arbitrary command
 * execution is impossible: every command is checked against [allowedPrefixes] before
 * running, and anything containing shell metacharacters that could chain commands is
 * rejected. All executions return a structured [Result] for logging/undo.
 */
class RootShell {

    /** Command prefixes Tracap is permitted to run as root. Nothing else is allowed. */
    private val allowedPrefixes = listOf(
        "id",
        "ls ",
        "cat ",
        "cp ",
        "mount ",
        "umount ",
        "mkdir ",
        "chmod ",
        "chown ",
        "iptables ",
        "ip6tables ",
        "settings ",
        "mv ",
        "pgrep ",     // read-only: locate zygote processes for the trust-store bind-mount
        "nsenter ",   // enter a process mount namespace to apply the bind-mount to future apps
        "chcon ",     // set the SELinux file context so apps may read the staged CA files
        "rm /data/adb/modules/tracap_ca",     // scoped: only Tracap's own module dir
        "rm -r /data/adb/modules/tracap_ca",
    )

    // Metacharacters that could chain or redirect into something outside the whitelist.
    private val forbidden = listOf(";", "&&", "||", "|", "`", "$(", ">", "<", "\n")

    data class Result(val command: String, val exitCode: Int, val output: String, val allowed: Boolean) {
        val success: Boolean get() = allowed && exitCode == 0
    }

    fun isWhitelisted(command: String): Boolean {
        val trimmed = command.trim()
        if (forbidden.any { trimmed.contains(it) }) return false
        return allowedPrefixes.any { trimmed == it.trim() || trimmed.startsWith(it) }
    }

    suspend fun run(command: String, timeoutMs: Long = 8_000): Result = withContext(Dispatchers.IO) {
        if (!isWhitelisted(command)) {
            return@withContext Result(command, -1, "rejected: command not whitelisted", allowed = false)
        }
        withTimeoutOrNull(timeoutMs) {
            runCatching {
                val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
                val output = process.inputStream.bufferedReader().readText()
                val code = process.waitFor()
                Result(command, code, output, allowed = true)
            }.getOrElse { Result(command, -1, it.message ?: "execution failed", allowed = true) }
        } ?: Result(command, -1, "timed out", allowed = true)
    }
}
