package com.tracap.core.root

import android.content.Context
import android.os.Build
import com.tracap.core.cert.CertificateManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Single coordination point for all root features, enforcing the safety contract:
 *
 *  - Root access is verified with a timeout; a broken `su` never hangs the app.
 *  - Every root command runs through the WHITELISTED [RootShell]; arbitrary execution
 *    is impossible.
 *  - Every system modification is reversible and recorded in [OperationLog].
 *  - Any failure in a root operation falls back silently to the non-root equivalent.
 *  - Never writes to /system directly (Magisk systemless overlays only), never touches
 *    bootloader/recovery/kernel/other partitions, never changes SELinux, never kills
 *    system processes.
 *
 * All features are gated behind [refreshStatus] returning a rooted device AND an explicit
 * user opt-in ([rootFeaturesEnabled]).
 */
class RootManager(
    private val context: Context,
    certManager: CertificateManager,
    private val detector: RootDetector = RootDetector(),
    val shell: RootShell = RootShell(),
    val log: OperationLog = OperationLog(),
) {
    val systemCaInstaller = SystemCaInstaller(shell, log, certManager)
    val iptablesCapture = IptablesCapture(shell, log)
    val certPinningBypass = CertPinningBypass(
        shell, log,
        unpinningScript = {
            runCatching {
                context.assets.open("tracap/unpinning.js").bufferedReader().use { it.readText() }
            }.getOrNull()
        },
        stageDir = { File(context.cacheDir, "tracap-pinning") },
    )

    private val _status = MutableStateFlow(RootDetector.RootStatus(isRooted = false, hasSuBinary = false, hasMagisk = false, suReachable = false))
    val status: StateFlow<RootDetector.RootStatus> = _status

    private val _rootFeaturesEnabled = MutableStateFlow(false)
    val rootFeaturesEnabled: StateFlow<Boolean> = _rootFeaturesEnabled

    suspend fun refreshStatus(): RootDetector.RootStatus =
        detector.detect().also { _status.value = it }

    /** User opt-in toggle. Root features stay inert until both rooted AND enabled. */
    fun setRootFeaturesEnabled(enabled: Boolean) { _rootFeaturesEnabled.value = enabled }

    private fun gateOpen(): Boolean = _status.value.isRooted && _rootFeaturesEnabled.value

    /** Install the MITM CA systemlessly; falls back to live bind-mount, then reports failure. */
    suspend fun installSystemCa(): Outcome {
        if (!gateOpen()) return Outcome.NotEligible
        val cacheDir = File(context.cacheDir, "tracap-ca")
        val systemless = runCatching {
            systemCaInstaller.installSystemless(cacheDir)
        }.getOrNull()
        if (systemless?.success == true) return Outcome.Success(systemless.detail)

        val direct = runCatching {
            systemCaInstaller.installDirect(Build.VERSION.SDK_INT, cacheDir)
        }.getOrNull()
        if (direct?.success == true) return Outcome.Success(direct.detail)

        return Outcome.FellBack(direct?.detail ?: systemless?.detail ?: "install failed")
    }

    suspend fun uninstallSystemCa(): Boolean =
        gateOpen() && runCatching { systemCaInstaller.uninstall() }.getOrDefault(false)

    /** Install the MITM CA into the live trust store now (no reboot); falls back on failure. */
    suspend fun installSystemCaDirect(sdkInt: Int): Outcome {
        if (!gateOpen()) return Outcome.NotEligible
        return runCatching {
            val result = systemCaInstaller.installDirect(sdkInt, File(context.cacheDir, "tracap-ca"))
            if (result.success) Outcome.Success(result.detail) else Outcome.FellBack(result.detail)
        }.getOrElse { Outcome.FellBack(it.message ?: "install failed") }
    }

    suspend fun uninstallSystemCaDirect(sdkInt: Int): Boolean =
        gateOpen() && runCatching { systemCaInstaller.uninstallDirect(sdkInt) }.getOrDefault(false)

    /** Start iptables-based capture; on any failure, cleans up and signals fallback to VPN. */
    suspend fun startIptablesCapture(proxyPort: Int): Outcome {
        if (!gateOpen()) return Outcome.NotEligible
        val uid = runCatching { context.packageManager.getApplicationInfo(context.packageName, 0).uid }
            .getOrDefault(-1)
        return runCatching {
            if (iptablesCapture.start(proxyPort, uid)) Outcome.Success("iptables redirect active")
            else Outcome.FellBack("iptables start failed; use VPN capture")
        }.getOrElse {
            runCatching { iptablesCapture.stop() }
            Outcome.FellBack(it.message ?: "iptables error; use VPN capture")
        }
    }

    suspend fun stopIptablesCapture(): Boolean =
        runCatching { iptablesCapture.stop() }.getOrDefault(false)

    /** Undo any logged, reversible modification by running its recorded undo command. */
    suspend fun undo(entryId: Long): Boolean {
        val entry = log.reversible().firstOrNull { it.id == entryId } ?: return false
        val undo = entry.undoCommand ?: return false
        val result = shell.run(undo)
        if (result.success) log.markUndone(entryId)
        return result.success
    }

    sealed interface Outcome {
        data class Success(val detail: String) : Outcome
        /** A root op failed but the app silently continues in non-root mode. */
        data class FellBack(val detail: String) : Outcome
        data object NotEligible : Outcome
    }
}
