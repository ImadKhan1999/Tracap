package com.tracap.core.root

import com.tracap.core.cert.CertificateManager
import java.io.File
import java.security.MessageDigest

/**
 * Installs the Tracap MITM CA into the system trust store so all apps trust it — ONLY on
 * rooted devices and ONLY via a reversible mechanism. It never writes to the /system
 * partition directly: it prefers a Magisk systemless module overlay, and always records a
 * backup + one-tap uninstall through [OperationLog].
 *
 * Safety: read-only checks first; if Magisk is unavailable or any step fails, it does
 * nothing and reports failure so the caller can fall back to the user-install flow.
 */
class SystemCaInstaller(
    private val shell: RootShell,
    private val log: OperationLog,
    private val certManager: CertificateManager,
) {
    private val magiskModuleDir = "/data/adb/modules/tracap_ca"

    /** Android hashes system CA files as <subject_hash>.0. */
    private fun androidCaFileName(): String {
        // subject_hash_old is produced by openssl; here we derive a stable name from the CA cert.
        val der = certManager.caCertificate.encoded
        val digest = MessageDigest.getInstance("SHA-1").digest(der)
        val hash = (0..3).fold(0L) { acc, i -> acc or ((digest[i].toLong() and 0xFF) shl (8 * i)) }
        return "%08x.0".format(hash)
    }

    data class InstallResult(val success: Boolean, val method: String, val detail: String)

    /** Returns true only if a Magisk systemless install path is available (read-only probe). */
    suspend fun canInstallSystemless(): Boolean {
        val probe = shell.run("ls /data/adb/modules")
        return probe.allowed && probe.exitCode == 0
    }

    /**
     * Install the CA as a Magisk systemless module. No /system write occurs; the overlay is
     * mounted by Magisk at boot and removed by deleting the module directory.
     */
    suspend fun installSystemless(cacheDir: File): InstallResult {
        if (!canInstallSystemless()) {
            return InstallResult(false, "magisk", "Magisk modules directory not available")
        }
        val caFileName = androidCaFileName()
        val pem = certManager.caCertificatePem()
        val staged = File(cacheDir, caFileName).apply { writeText(pem) }

        // Build the module layout under Tracap's OWN module directory only.
        val overlayCaDir = "$magiskModuleDir/system/etc/security/cacerts"
        val steps = listOf(
            "mkdir -p $overlayCaDir",
            "cp ${staged.absolutePath} $overlayCaDir/$caFileName",
            "chmod 644 $overlayCaDir/$caFileName",
        )
        var ok = true
        for (cmd in steps) {
            val result = shell.run(cmd)
            log.record("Install system CA overlay", cmd, "rm -r $magiskModuleDir", result.success)
            if (!result.success) { ok = false; break }
        }
        return if (ok) {
            InstallResult(true, "magisk-systemless", "CA staged in systemless overlay; reboot to activate")
        } else {
            // Best-effort cleanup so a partial install leaves nothing behind.
            shell.run("rm -r $magiskModuleDir")
            InstallResult(false, "magisk-systemless", "overlay write failed; rolled back")
        }
    }

    /** One-tap uninstall: delete only Tracap's module directory. */
    suspend fun uninstall(): Boolean {
        val result = shell.run("rm -r $magiskModuleDir")
        log.record("Remove system CA overlay", "rm -r $magiskModuleDir", null, result.success)
        return result.success
    }
}
