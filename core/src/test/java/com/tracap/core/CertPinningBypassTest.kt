package com.tracap.core

import com.tracap.core.root.CertPinningBypass
import com.tracap.core.root.RootShell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CertPinningBypassTest {

    @Test fun stagedScriptPathIsUnderLocalTmp() {
        assertEquals("/data/local/tmp/tracap-unpinning.js", CertPinningBypass.stagedScriptPath())
    }

    @Test fun fridaCommandsTargetThePackageAndScript() {
        val path = CertPinningBypass.stagedScriptPath()
        assertEquals(
            "frida -U -f com.example.app -l $path --runtime=v8",
            CertPinningBypass.fridaSpawnCommand("com.example.app", path),
        )
        assertEquals(
            "frida -U com.example.app -l $path --runtime=v8",
            CertPinningBypass.fridaAttachCommand("com.example.app", path),
        )
    }

    /** The frida command is shown to the user, so it must never carry shell metacharacters. */
    @Test fun fridaCommandCarriesNoShellMetacharacters() {
        val cmd = CertPinningBypass.fridaSpawnCommand("com.example.app", CertPinningBypass.stagedScriptPath())
        listOf(";", "&&", "||", "|", "`", "$(", ">", "<", "\n", "&").forEach {
            assertFalse("unexpected metacharacter '$it' in: $cmd", cmd.contains(it))
        }
    }

    /** Staging the script uses only RootShell-whitelisted commands. */
    @Test fun stagingCommandsAreWhitelisted() {
        val shell = RootShell()
        val staged = CertPinningBypass.stagedScriptPath()
        assertTrue(shell.isWhitelisted("cp /data/user/0/com.tracap.app/cache/tracap-pinning/tracap-unpinning.js $staged"))
        assertTrue(shell.isWhitelisted("chmod 644 $staged"))
    }
}
