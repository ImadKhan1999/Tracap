package com.tracap.core.root

import com.tracap.core.cert.CertificateManager
import java.io.File
import java.security.MessageDigest

/**
 * Installs the Tracap MITM CA into the system trust store so all apps trust it — ONLY on
 * rooted devices and ONLY via a reversible mechanism. It never writes to the /system
 * partition directly: it builds a Magisk systemless module under its OWN module directory
 * and records a one-tap uninstall through [OperationLog].
 *
 * The module covers both trust-store layouts:
 *  - Android 7–13 read `/system/etc/security/cacerts`, which Magisk overlays from the module.
 *  - Android 14+ read `/apex/com.android.conscrypt/cacerts`; a `service.sh` in the module
 *    bind-mounts a merged copy over that path (and into the running zygote mount namespaces)
 *    at boot.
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

    /**
     * Android stores each system CA as `<subject_hash_old>.0`. OpenSSL's `subject_hash_old`
     * (X509_NAME_hash_old) is the first four bytes of the MD5 of the DER-encoded subject name,
     * read little-endian, printed as eight lowercase hex digits. Using any other value means
     * Android never finds the certificate.
     */
    private fun androidCaFileName(): String =
        subjectHashOld(certManager.caCertificate.subjectX500Principal.encoded) + ".0"

    data class InstallResult(val success: Boolean, val method: String, val detail: String)

    /** Returns true only if a Magisk systemless install path is available (read-only probe). */
    suspend fun canInstallSystemless(): Boolean {
        val probe = shell.run("ls /data/adb/modules")
        return probe.allowed && probe.exitCode == 0
    }

    /**
     * Install the CA as a Magisk systemless module. No /system write occurs; the overlay and the
     * APEX bind-mount are applied by Magisk at boot and removed by deleting the module directory.
     */
    suspend fun installSystemless(cacheDir: File): InstallResult {
        if (!canInstallSystemless()) {
            return InstallResult(false, "magisk", "Magisk modules directory not available")
        }
        val caFileName = androidCaFileName()
        val pem = certManager.caCertificatePem()

        // Stage every file in app-private storage first (no root needed), then copy into the
        // module directory with whitelisted commands only.
        val stagedCert = File(cacheDir, caFileName).apply { writeText(pem) }
        val stagedProp = File(cacheDir, "module.prop").apply { writeText(MODULE_PROP) }
        val stagedService = File(cacheDir, "service.sh").apply { writeText(SERVICE_SH) }

        val overlayCaDir = "$magiskModuleDir/system/etc/security/cacerts"
        val steps = listOf(
            "mkdir -p $overlayCaDir",
            "cp ${stagedCert.absolutePath} $overlayCaDir/$caFileName",
            "chmod 644 $overlayCaDir/$caFileName",
            "cp ${stagedProp.absolutePath} $magiskModuleDir/module.prop",
            "cp ${stagedService.absolutePath} $magiskModuleDir/service.sh",
            "chmod 755 $magiskModuleDir/service.sh",
        )
        var ok = true
        for (cmd in steps) {
            val result = shell.run(cmd)
            log.record("Install system CA overlay", cmd, "rm -r $magiskModuleDir", result.success)
            if (!result.success) { ok = false; break }
        }
        return if (ok) {
            InstallResult(
                true, "magisk-systemless",
                "CA staged as $caFileName in a systemless module (overlay + APEX bind-mount); reboot to activate",
            )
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

    companion object {
        /** OpenSSL subject_hash_old: first 4 bytes of MD5(subject DER), little-endian, as %08x. */
        fun subjectHashOld(subjectDer: ByteArray): String {
            val md5 = MessageDigest.getInstance("MD5").digest(subjectDer)
            val hash = (md5[0].toLong() and 0xFF) or
                ((md5[1].toLong() and 0xFF) shl 8) or
                ((md5[2].toLong() and 0xFF) shl 16) or
                ((md5[3].toLong() and 0xFF) shl 24)
            return "%08x".format(hash)
        }

        private const val MODULE_PROP =
            "id=tracap_ca\n" +
                "name=Tracap System CA\n" +
                "version=v1.1.0\n" +
                "versionCode=2\n" +
                "author=ImadLabs\n" +
                "description=Adds the Tracap debugging CA to the system trust store (reversible; remove the module to undo).\n"

        // Runs at boot (late_start service). Android 14+ only: overlay the module's cacerts is enough
        // for 7-13, but 14+ read the conscrypt APEX, which a module overlay does not cover.
        private val SERVICE_SH =
            "#!/system/bin/sh\n" +
                "MODDIR=\${0%/*}\n" +
                "API=\$(getprop ro.build.version.sdk)\n" +
                "[ \"\$API\" -lt 34 ] && exit 0\n" +
                "TMP=/data/local/tmp/tracap-cacerts\n" +
                "rm -rf \"\$TMP\"; mkdir -p \"\$TMP\"\n" +
                "cp -f /apex/com.android.conscrypt/cacerts/* \"\$TMP\"/ 2>/dev/null\n" +
                "cp -f \"\$MODDIR\"/system/etc/security/cacerts/* \"\$TMP\"/\n" +
                "chmod 644 \"\$TMP\"/*; chown 0:0 \"\$TMP\"/*\n" +
                "chcon u:object_r:system_security_cacerts_file:s0 \"\$TMP\"/* 2>/dev/null\n" +
                "mount --bind \"\$TMP\" /apex/com.android.conscrypt/cacerts\n" +
                "for z in \$(pgrep -f zygote); do\n" +
                "  nsenter --mount=/proc/\$z/ns/mnt -- mount --bind \"\$TMP\" /apex/com.android.conscrypt/cacerts 2>/dev/null\n" +
                "done\n"
    }
}
