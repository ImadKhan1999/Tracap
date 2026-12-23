package com.tracap.app.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.app.data.AppSettings
import com.tracap.app.data.SettingsStore
import com.tracap.app.update.Updater
import com.tracap.core.cert.CertificateManager
import com.tracap.core.proxy.ProxyChain
import com.tracap.core.root.OperationLog
import com.tracap.core.root.RootDetector
import com.tracap.core.root.RootManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val certManager: CertificateManager,
    private val rootManager: RootManager,
    private val proxyChain: ProxyChain,
    private val settingsStore: SettingsStore,
    private val updater: Updater,
) : ViewModel() {

    val rootStatus: StateFlow<RootDetector.RootStatus> = rootManager.status
    val rootFeaturesEnabled: StateFlow<Boolean> = rootManager.rootFeaturesEnabled
    val operationLog: StateFlow<List<OperationLog.Entry>> = rootManager.log.entries

    val settings: StateFlow<AppSettings> =
        settingsStore.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _rootMessage = MutableStateFlow<String?>(null)
    val rootMessage: StateFlow<String?> = _rootMessage

    init { viewModelScope.launch { rootManager.refreshStatus() } }

    fun refreshRoot() = viewModelScope.launch { rootManager.refreshStatus() }

    fun setRootFeaturesEnabled(enabled: Boolean) = rootManager.setRootFeaturesEnabled(enabled)

    fun setSslDecrypt(enabled: Boolean) = viewModelScope.launch { settingsStore.setSslDecrypt(enabled) }

    fun checkForUpdates() = updater.check(manual = true)

    fun setUpstreamProxy(choice: String, host: String, port: Int) {
        proxyChain.upstream = when (choice) {
            "HTTP" -> ProxyChain.UpstreamProxy.Http(host, port)
            "SOCKS5" -> ProxyChain.UpstreamProxy.Socks5(host, port)
            "Tor" -> ProxyChain.UpstreamProxy.Tor()
            else -> ProxyChain.UpstreamProxy.None
        }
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
