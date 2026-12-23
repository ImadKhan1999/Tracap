package com.tracap.core.root

import java.io.File

/**
 * Helps bypass certificate pinning for an app you are actively debugging on your own rooted
 * device, so Tracap can decrypt traffic from apps that pin their own certificate and ignore
 * even the system CA store.
 *
 * Most apps are already covered by the system-CA install ([SystemCaInstaller]): they trust the
 * platform store and, once Tracap's CA is in it, their TLS validates against Tracap with no
 * per-app change. Pinning is the remaining case — an app that checks for a specific certificate
 * regardless of the trust store. Defeating that means hooking the app's own verification code at
 * runtime, which requires a hooking framework. Tracap supports the two standard ones:
 *
 *  - [Backend.FRIDA] — Tracap stages its bundled universal unpinning script to the device and
 *    gives you the exact `frida` command to run against the target (frida-server running as root).
 *  - [Backend.XPOSED] — with LSPosed/Xposed installed, the same hooks run in-process once Tracap's
 *    module is enabled and scoped to the target app.
 *
 * [Backend.SYSTEM_TRUST] is not a hook at all: it simply relies on the system-CA install, which is
 * enough for every app that does not pin. It is listed so the UI can say so plainly.
 *
 * Nothing here escalates privileges or runs arbitrary code: staging uses only the whitelisted
 * `cp`/`chmod`, and the frida command is handed to the user to run, never run with elevated,
 * unbounded shell access. The hooks only ever touch the selected app's TLS verification.
 */
class CertPinningBypass(
    private val shell: RootShell,
    private val log: OperationLog,
    /** Supplies the bundled unpinning script's contents (Android reads it from assets). */
    private val unpinningScript: suspend () -> String? = { null },
    /** A writable directory Tracap can stage the script from before root-copying it. */
    private val stageDir: () -> File? = { null },
) {

    enum class Backend { SYSTEM_TRUST, FRIDA, XPOSED }

    data class BackendStatus(val backend: Backend, val available: Boolean, val detail: String)

    /** Probe which bypass backends are available on this device (read-only). */
    suspend fun availableBackends(): List<BackendStatus> {
        val fridaPresent = shell.run("ls /data/local/tmp").let { it.allowed && it.output.contains("frida") }
        val xposedPresent = shell.run("ls /data/adb/modules").let {
            it.allowed && (it.output.contains("lsposed") || it.output.contains("xposed"))
        }
        return listOf(
            BackendStatus(
                Backend.SYSTEM_TRUST, true,
                "No hook needed: covers every app that trusts the system store once the CA is installed",
            ),
            BackendStatus(
                Backend.FRIDA, fridaPresent,
                if (fridaPresent) {
                    "frida-server detected — Tracap stages its unpinning script and gives you the command"
                } else {
                    "frida-server not found in /data/local/tmp (install it to bypass pinning)"
                },
            ),
            BackendStatus(
                Backend.XPOSED, xposedPresent,
                if (xposedPresent) "LSPosed/Xposed detected — enable the Tracap module and scope the app" else "LSPosed/Xposed not installed",
            ),
        )
    }

    /**
     * Prepare pinning bypass for [targetPackage] using [backend]. Returns a handle string (which
     * for Frida carries the exact command to run) or null if the backend is not usable. Only TLS
     * verification is ever affected; nothing is run with unbounded privilege.
     */
    suspend fun enable(targetPackage: String, backend: Backend): String? = when (backend) {
        Backend.SYSTEM_TRUST -> {
            val handle = "pinning:SYSTEM_TRUST:$targetPackage"
            log.record(
                "No pinning hook needed for $targetPackage (system-store trust covers it)",
                handle, null, success = true,
            )
            handle
        }

        Backend.FRIDA -> {
            val script = unpinningScript()
            val dir = stageDir()
            if (script.isNullOrBlank() || dir == null) {
                null
            } else {
                val local = File(dir, SCRIPT_NAME).apply { parentFile?.mkdirs(); writeText(script) }
                val staged = stagedScriptPath()
                val copied = shell.run("cp ${local.absolutePath} $staged").success &&
                    shell.run("chmod 644 $staged").success
                if (!copied) {
                    null
                } else {
                    val command = fridaSpawnCommand(targetPackage, staged)
                    val handle = "pinning:FRIDA:$targetPackage"
                    log.record(
                        "Staged unpinning script for $targetPackage; run: $command",
                        handle, null, success = true,
                    )
                    handle
                }
            }
        }

        Backend.XPOSED -> {
            val handle = "pinning:XPOSED:$targetPackage"
            log.record(
                "Enable Tracap's LSPosed module and scope it to $targetPackage to hook its TLS verification",
                handle, null, success = true,
            )
            handle
        }
    }

    /** Revert a previously enabled bypass. Tracap started no persistent process, so this is a note. */
    suspend fun disable(handle: String): Boolean {
        log.record("Stop the pinning bypass for $handle (stop frida / disable the module)", handle, null, success = true)
        return true
    }

    /** The scope of app internals this feature is permitted to touch. For UI disclosure. */
    fun scopeDisclosure(): String =
        "Hooks only TLS/SSL certificate-verification methods of the selected app. " +
            "Does not read app data, modify files, or touch other apps or system processes."

    companion object {
        /** The bundled asset Tracap ships, staged to the device for Frida to load. */
        const val SCRIPT_NAME = "tracap-unpinning.js"

        /** Where the script is staged so frida-server (running as root) can read it. */
        fun stagedScriptPath(): String = "/data/local/tmp/$SCRIPT_NAME"

        /** Spawn the target under the unpinning script (preferred: hooks before any pinning runs). */
        fun fridaSpawnCommand(targetPackage: String, scriptPath: String): String =
            "frida -U -f $targetPackage -l $scriptPath --runtime=v8"

        /** Attach to an already-running target (use when it cannot be spawned fresh). */
        fun fridaAttachCommand(targetPackage: String, scriptPath: String): String =
            "frida -U $targetPackage -l $scriptPath --runtime=v8"
    }
}
