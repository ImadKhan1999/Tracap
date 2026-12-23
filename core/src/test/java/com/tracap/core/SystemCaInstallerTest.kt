package com.tracap.core

import com.tracap.core.root.SystemCaInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemCaInstallerTest {

    /**
     * Authoritative vector from `openssl x509 -subject_hash_old` for a certificate with subject
     * "CN=Tracap Root CA, O=Tracap, OU=Debug Proxy". The bytes below are that subject's DER
     * encoding; OpenSSL reports the hash as 688ed64b. Android uses exactly this name to find a
     * system CA, so the installer must produce the same value.
     */
    @Test fun subjectHashOldMatchesOpenssl() {
        val subjectDerHex =
            "30403117301506035504030c0e54726163617020526f6f74204341310f300d06035504" +
                "0a0c0654726163617031143012060355040b0c0b44656275672050726f7879"
        val der = subjectDerHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals("688ed64b", SystemCaInstaller.subjectHashOld(der))
    }

    @Test fun trustStorePathSplitsAtApi34() {
        assertEquals("/system/etc/security/cacerts", SystemCaInstaller.trustStorePath(24))
        assertEquals("/system/etc/security/cacerts", SystemCaInstaller.trustStorePath(33))
        assertEquals("/apex/com.android.conscrypt/cacerts", SystemCaInstaller.trustStorePath(34))
        assertEquals("/apex/com.android.conscrypt/cacerts", SystemCaInstaller.trustStorePath(37))
    }

    @Test fun directInstallCommandsAreExactAndWhitelisted() {
        val work = SystemCaInstaller.WORK_DIR
        // Android 14+ (API 34): seed from and mount over BOTH /system and the Conscrypt APEX, label
        // system_file. This is the exact recipe proven end-to-end in the CI emulator matrix.
        val core = SystemCaInstaller.directInstallCommands(
            sdkInt = 34, workDir = work, stagedCertPath = "/data/cert.pem", caFileName = "688ed64b.0",
        )
        assertEquals(
            listOf(
                "mkdir -p $work",
                "cp -rf /system/etc/security/cacerts/. $work",
                "cp -rf /apex/com.android.conscrypt/cacerts/. $work",
                "cp -f /data/cert.pem $work/688ed64b.0",
                "chmod 644 $work/688ed64b.0",
                "chown 0:0 $work/688ed64b.0",
                "chcon -R u:object_r:system_file:s0 $work",
                "mount --bind $work /system/etc/security/cacerts",
                "mount --bind $work /apex/com.android.conscrypt/cacerts",
            ),
            core,
        )
        // Android 7-13 (API 28): only /system exists, so one seed and one mount.
        val legacy = SystemCaInstaller.directInstallCommands(28, work, "/data/cert.pem", "688ed64b.0")
        assertEquals(
            listOf(
                "mkdir -p $work",
                "cp -rf /system/etc/security/cacerts/. $work",
                "cp -f /data/cert.pem $work/688ed64b.0",
                "chmod 644 $work/688ed64b.0",
                "chown 0:0 $work/688ed64b.0",
                "chcon -R u:object_r:system_file:s0 $work",
                "mount --bind $work /system/etc/security/cacerts",
            ),
            legacy,
        )
        // Each zygote is mounted over every store path.
        val zygote = SystemCaInstaller.zygoteMountCommands(34, work, listOf(111, 222))
        assertEquals(
            listOf(
                "nsenter --mount=/proc/111/ns/mnt -- mount --bind $work /system/etc/security/cacerts",
                "nsenter --mount=/proc/111/ns/mnt -- mount --bind $work /apex/com.android.conscrypt/cacerts",
                "nsenter --mount=/proc/222/ns/mnt -- mount --bind $work /system/etc/security/cacerts",
                "nsenter --mount=/proc/222/ns/mnt -- mount --bind $work /apex/com.android.conscrypt/cacerts",
            ),
            zygote,
        )
        // Every command must pass the RootShell whitelist and metacharacter guard.
        val shell = com.tracap.core.root.RootShell()
        assertTrue((core + legacy + zygote).all(shell::isWhitelisted))
    }
}
