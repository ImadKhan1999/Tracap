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
        cacheDir.mkdirs()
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

    /**
     * Install the CA into the LIVE system trust store immediately, without Magisk and without a
     * reboot, by bind-mounting a merged copy of the trust store over it — in the global mount
     * namespace and in every zygote's namespace, so apps started afterwards trust the CA at once.
     *
     * This is the path that makes most apps decryptable in a debugging session: the large majority
     * of apps honour the system store but ignore user-installed certificates. It is fully reversible
     * ([uninstallDirect] unmounts it, and a reboot clears it since nothing on disk changed) and only
     * ever mounts over the trust-store directory — never any other path, and never a write to a real
     * partition.
     *
     * Returns a failure (not an exception) if any step is refused, so the caller can fall back.
     */
    suspend fun installDirect(sdkInt: Int, cacheDir: File): InstallResult {
        val caFileName = androidCaFileName()
        val staged = File(cacheDir, caFileName).apply { parentFile?.mkdirs(); writeText(certManager.caCertificatePem()) }
        val target = trustStorePath(sdkInt)

        // Required: stage the merged store and bind-mount it in the global namespace.
        for (cmd in directInstallCommands(sdkInt, WORK_DIR, staged.absolutePath, caFileName)) {
            val result = shell.run(cmd)
            log.record("Install system CA (live)", cmd, "umount $target", result.success)
            if (!result.success) {
                uninstallDirect(sdkInt)
                return InstallResult(false, "live-bind-mount", "step failed, unmounted: $cmd")
            }
        }

        // Best-effort: also apply the mount inside each zygote's namespace. On Android 10+ apps are
        // forked into a private namespace, so this is what lets apps started afterwards see the CA;
        // on older versions the zygote shares the global namespace (and may lack `nsenter`), so a
        // failure here is fine — the global mount above already covers those apps.
        val zygotePids = findZygotePids()
        var zygoteMounts = 0
        for (cmd in zygoteMountCommands(sdkInt, WORK_DIR, zygotePids)) {
            if (shell.run(cmd).success) zygoteMounts++
        }
        return InstallResult(
            true, "live-bind-mount",
            "CA $caFileName bind-mounted over $target (global + $zygoteMounts/${zygotePids.size} " +
                "zygote namespaces); restart a target app to pick it up",
        )
    }

    /** Reverse [installDirect]: unmount the trust store globally and in each zygote namespace. */
    suspend fun uninstallDirect(sdkInt: Int): Boolean {
        val paths = storePaths(sdkInt)
        var ok = true
        for (target in paths) {
            ok = shell.run("umount $target").success && ok
            for (pid in findZygotePids()) {
                ok = shell.run("nsenter --mount=/proc/$pid/ns/mnt -- umount $target").success && ok
            }
        }
        log.record("Remove live system CA", "umount ${paths.joinToString(" ")}", null, ok)
        return ok
    }

    private suspend fun findZygotePids(): List<Int> {
        val probe = shell.run("pgrep -f zygote")
        if (!probe.success) return emptyList()
        return probe.output.split(Regex("\\s+")).mapNotNull { it.trim().toIntOrNull() }
    }

    companion object {
        /** Where the merged, mountable copy of the trust store is staged. */
        const val WORK_DIR = "/data/local/tmp/tracap-cacerts"

        /**
         * The trust-store directories to seed from and mount over. Android 14 (API 34) moved the
         * live store into the Conscrypt APEX, but apps still resolve some lookups through
         * /system/etc/security/cacerts, so on 34+ both must carry the merged store (proven across
         * API 34-37 in CI). Before 34 only /system exists.
         */
        fun storePaths(sdkInt: Int): List<String> =
            if (sdkInt >= 34) {
                listOf("/system/etc/security/cacerts", "/apex/com.android.conscrypt/cacerts")
            } else {
                listOf("/system/etc/security/cacerts")
            }

        /** The primary store path apps read on this API level (APEX on 34+, /system before). */
        fun trustStorePath(sdkInt: Int): String = storePaths(sdkInt).last()

        /**
         * The SELinux type a CA file must carry so apps may read it through the mount. `system_file`
         * is what CI proves anchors a chain across every API level 24-37; the labels Android renamed
         * the on-disk store to over the years are not required for a bind-mounted copy.
         */
        fun cacertsContext(sdkInt: Int): String = "system_file"

        /**
         * The exact, ordered root commands for a live install. Kept as a pure function so the unit
         * test can pin it and the CI integration test can run the very same sequence. Every command
         * is whitelisted by [RootShell] and free of shell metacharacters.
         */
        fun directInstallCommands(
            sdkInt: Int,
            workDir: String,
            stagedCertPath: String,
            caFileName: String,
        ): List<String> {
            val paths = storePaths(sdkInt)
            return buildList {
                add("mkdir -p $workDir")
                paths.forEach { add("cp -rf $it/. $workDir") }        // seed from each existing store
                add("cp -f $stagedCertPath $workDir/$caFileName")     // add Tracap's CA
                add("chmod 644 $workDir/$caFileName")
                add("chown 0:0 $workDir/$caFileName")
                add("chcon -R u:object_r:${cacertsContext(sdkInt)}:s0 $workDir")
                paths.forEach { add("mount --bind $workDir $it") }    // live, global namespace
            }
        }

        /** Best-effort per-zygote namespace mounts (needed on Android 10+), over every store path. */
        fun zygoteMountCommands(sdkInt: Int, workDir: String, zygotePids: List<Int>): List<String> =
            zygotePids.flatMap { pid ->
                storePaths(sdkInt).map { "nsenter --mount=/proc/$pid/ns/mnt -- mount --bind $workDir $it" }
            }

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
