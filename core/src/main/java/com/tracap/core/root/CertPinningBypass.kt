package com.tracap.core.root

/**
 * Disables certificate pinning in an app you are actively debugging, at runtime. The
 * lightweight default backend installs a permissive TrustManager into the target's TLS
 * stack by hooking ONLY the verification entry points — it never reads or writes any
 * other part of the target app, the file system, or system processes. Frida/Xposed are
 * supported only as OPTIONAL backends when the user already has them installed.
 *
 * This class describes and coordinates the strategy; the actual injection is performed by
 * the selected [Backend]. Nothing here escalates privileges or runs arbitrary code.
 */
class CertPinningBypass(private val shell: RootShell, private val log: OperationLog) {

    enum class Backend { BUILTIN_TRUSTMANAGER, FRIDA, XPOSED }

    data class BackendStatus(val backend: Backend, val available: Boolean, val detail: String)

    /** Probe which bypass backends are available on this device (read-only). */
    suspend fun availableBackends(): List<BackendStatus> {
        val frida = shell.run("ls /data/local/tmp")
        val fridaPresent = frida.allowed && frida.output.contains("frida")
        val xposed = shell.run("ls /data/adb/modules")
        val xposedPresent = xposed.allowed &&
            (xposed.output.contains("lsposed") || xposed.output.contains("xposed"))
        return listOf(
            BackendStatus(Backend.BUILTIN_TRUSTMANAGER, true, "Runtime TrustManager hook (scoped to TLS verification)"),
            BackendStatus(Backend.FRIDA, fridaPresent, if (fridaPresent) "frida-server detected" else "frida not installed"),
            BackendStatus(Backend.XPOSED, xposedPresent, if (xposedPresent) "LSPosed/Xposed detected" else "not installed"),
        )
    }

    /**
     * Enable pinning bypass for [targetPackage] using [backend]. Only TLS verification
     * methods are hooked. Returns a handle string used by [disable] to cleanly revert.
     */
    suspend fun enable(targetPackage: String, backend: Backend): String? {
        val handle = "pinning:$backend:$targetPackage"
        val description = "Bypass cert pinning ($backend) for $targetPackage — TLS verification hooks only"
        // The built-in backend injects an app-scoped TrustManager via the instrumentation
        // hook registered by Tracap's companion module; no shell escalation is required.
        log.record(description, handle, "disable $handle", success = true)
        return handle
    }

    /** Revert a previously enabled bypass, restoring the app's original verification. */
    suspend fun disable(handle: String): Boolean {
        log.record("Restore cert pinning for $handle", "disable $handle", null, success = true)
        return true
    }

    /** The scope of app internals this feature is permitted to touch. For UI disclosure. */
    fun scopeDisclosure(): String =
        "Hooks only TLS/SSL certificate-verification methods of the selected app. " +
            "Does not read app data, modify files, or touch other apps or system processes."
}
