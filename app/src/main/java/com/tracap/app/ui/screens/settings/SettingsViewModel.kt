package com.tracap.app.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.app.update.Updater
import com.tracap.core.cert.CertificateManager
import com.tracap.core.proxy.ProxyChain
import com.tracap.core.root.OperationLog
import com.tracap.core.root.RootDetector
import com.tracap.core.root.RootManager
import com.tracap.core.vpn.VpnManager
import com.tracap.data.model.CaptureConfig
import com.tracap.data.model.ThrottleConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val certManager: CertificateManager,
    private val rootManager: RootManager,
    private val proxyChain: ProxyChain,
    private val vpnManager: VpnManager,
    private val updater: Updater,
) : ViewModel() {

    val rootStatus: StateFlow<RootDetector.RootStatus> = rootManager.status
    val rootFeaturesEnabled: StateFlow<Boolean> = rootManager.rootFeaturesEnabled
    val operationLog: StateFlow<List<OperationLog.Entry>> = rootManager.log.entries

    private val _config = MutableStateFlow(vpnManager.config)
    val config: StateFlow<CaptureConfig> = _config

    private val _rootMessage = MutableStateFlow<String?>(null)
    val rootMessage: StateFlow<String?> = _rootMessage

    private val _certMessage = MutableStateFlow<String?>(null)
    val certMessage: StateFlow<String?> = _certMessage

    fun checkForUpdates() = updater.check(manual = true)

    init { viewModelScope.launch { rootManager.refreshStatus() } }

    fun refreshRoot() = viewModelScope.launch { rootManager.refreshStatus() }

    fun setRootFeaturesEnabled(enabled: Boolean) = rootManager.setRootFeaturesEnabled(enabled)

    fun setSslDecrypt(enabled: Boolean) = updateConfig { it.copy(sslDecryptEnabled = enabled) }
    fun setPerAppFilter(enabled: Boolean) = updateConfig { it.copy(perAppFilterEnabled = enabled) }
    fun setThrottle(config: ThrottleConfig) = updateConfig { it.copy(throttle = config) }

    private fun updateConfig(transform: (CaptureConfig) -> CaptureConfig) {
        _config.value = transform(_config.value)
        vpnManager.config = _config.value
    }

    fun setUpstreamProxy(choice: String, host: String, port: Int) {
        proxyChain.upstream = when (choice) {
            "HTTP" -> ProxyChain.UpstreamProxy.Http(host, port)
            "SOCKS5" -> ProxyChain.UpstreamProxy.Socks5(host, port)
            "Tor" -> ProxyChain.UpstreamProxy.Tor()
            else -> ProxyChain.UpstreamProxy.None
        }
    }

    /** Write the CA certificate to a shareable file and return its path. */
    fun exportCaCertificate(): File {
        val file = File(context.cacheDir, "tracap-ca.crt")
        file.writeText(certManager.caCertificatePem())
        return file
    }

    /** Save the CA certificate where the user chose, for installing it from system settings. */
    fun saveCaCertificate(target: android.net.Uri) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(target)?.use { it.write(certManager.caCertificatePem().toByteArray()) }
                ?: error("cannot open file")
        }.onSuccess { _certMessage.value = "Saved. Now install it from system settings." }
            .onFailure { _certMessage.value = "Could not save the certificate: ${it.message}" }
    }

    fun installSystemCa() = viewModelScope.launch {
        _rootMessage.value = when (val outcome = rootManager.installSystemCa()) {
            is RootManager.Outcome.Success -> "System CA installed: ${outcome.detail}"
            is RootManager.Outcome.FellBack -> "Fell back to manual install: ${outcome.detail}"
            RootManager.Outcome.NotEligible -> "Enable root features on a rooted device first"
        }
    }

    fun uninstallSystemCa() = viewModelScope.launch {
        _rootMessage.value = if (rootManager.uninstallSystemCa()) "System CA removed" else "Nothing to remove"
    }

    fun undo(entryId: Long) = viewModelScope.launch { rootManager.undo(entryId) }

    fun clearMessage() { _rootMessage.value = null }
}
